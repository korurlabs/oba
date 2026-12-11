package com.korur.oba.shrine.document.validator.folder;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.folder.DocumentFolderConstant;
import com.korur.oba.shrine.document.constant.folder.DocumentFolderExceptionLogConstant;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;

/**
 * Business rules of document folders that a request annotation can not check, because they
 * need the database. Each method throws a business exception that the global exception
 * handler turns into the error response, and runs inside the caller's transaction.
 *
 * @see DocumentFolderRepository
 * @see DocumentFolder
 */
@Component
@RequiredArgsConstructor
public class DocumentFolderValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentFolderValidator.class);

    private final DocumentFolderRepository documentFolderRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the organization has the folder and returns it. A folder of another organization
     * answers the same not found as a missing one, so its id reveals nothing to another tenant.
     * This is the single lookup of one folder by id, so no read or write can reach a folder of
     * another organization.
     *
     * @param organizationId the organization the caller acts in
     * @param folderId       the folder
     * @return the folder, a managed entity of the caller's transaction
     * @throws NotFoundException {@link ExceptionDomainDocumentError#NOT_DOCUMENT_FOLDER_FOUND} (DOC_NOT_003)
     *         when the organization has no folder with the id
     */
    public DocumentFolder ensureFolderExists(UUID organizationId, UUID folderId) {
        return documentFolderRepository.findByIdAndOrganizationId(folderId, organizationId)
                .orElseThrow(() -> {
                    // Logged with both ids, so a probe for another tenant's folder shows in the logs.
                    loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                            DocumentFolderExceptionLogConstant.FOLDER_NOT_FOUND, folderId, organizationId);
                    return new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND);
                });
    }

    /**
     * Ensures no folder under the same parent has the name, case ignored, so a folder is found by
     * its path without ambiguity. The same name may exist under different parents. The folder
     * being renamed is left out, so it may keep its name or change only its case. Two requests
     * that race past this check are stopped by the unique index, see {@link #ensureNameFreeOnSave}.
     *
     * @param organizationId the organization the caller acts in
     * @param parentId       the parent the name must be unique under; null for the root level
     * @param name           the trimmed name
     * @param exceptFolderId the folder being renamed, or null on create
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_FOLDER_NAME_TAKEN}
     *         (DOC_STA_003) when a sibling has the name
     */
    public void ensureNameFree(UUID organizationId, UUID parentId, String name, UUID exceptFolderId) {
        if (isNameTaken(organizationId, parentId, name, exceptFolderId)) {
            // A client mistake: the name is not logged, only where it was refused.
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentFolderExceptionLogConstant.FOLDER_NAME_TAKEN,
                    parentId, organizationId);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN);
        }
    }

    /**
     * Turns a save that failed on the sibling name index into the same refusal as
     * {@link #ensureNameFree}: another request took the name between the check and the save. Any
     * other failure is left to the caller, which re-throws it.
     *
     * @param exception      the failure of the save
     * @param organizationId the organization the caller acts in
     * @param parentId       the parent of the folder; null for the root level
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_FOLDER_NAME_TAKEN}
     *         (DOC_STA_003) when the unique index refused the name
     */
    public void ensureNameFreeOnSave(DataIntegrityViolationException exception, UUID organizationId, UUID parentId) {
        if (isNameIndexViolation(exception)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentFolderExceptionLogConstant.FOLDER_NAME_TAKEN,
                    parentId, organizationId);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN);
        }
    }

    /**
     * Ensures the folder fits under the new parent: the parent is not the folder itself or one of
     * its own subfolders, which would make a loop that no longer reaches the root, and no folder
     * under the new parent has its name, case ignored. The tree has no depth limit. The parent,
     * when given, is already known to be a folder of the organization.
     *
     * @param organizationId the organization the caller acts in
     * @param folder         the folder to move
     * @param parentId       the new parent; null for the root level
     * @param folders        every folder of the organization, read in the caller's transaction
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_DOCUMENT_FOLDER_MOVE_INTO_OWN_SUBTREE}
     *         (DOC_VAL_006) when the new parent is the folder or lies inside its subtree
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_FOLDER_NAME_TAKEN}
     *         (DOC_STA_003) when a folder under the new parent has the name
     */
    public void ensureFitsUnder(UUID organizationId, DocumentFolder folder, UUID parentId,
                                List<DocumentFolder> folders) {
        // A folder can not move into itself or below one of its own subfolders
        if (isInsideSubtree(folder.getId(), parentId, folders)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DocumentFolderExceptionLogConstant.FOLDER_MOVE_INTO_OWN_SUBTREE, folder.getId(), parentId,
                    organizationId);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_FOLDER_MOVE_INTO_OWN_SUBTREE);
        }

        // No folder under the new parent may have its name
        ensureNameFree(organizationId, parentId, folder.getName(), folder.getId());
    }

    /**
     * Whether the target lies on or below the folder: the walk from the target up through its
     * ancestors meets the folder. The root level (null) lies below no folder. The walk stops after
     * as many steps as there are folders, so a loop already in the data can not hang the request.
     */
    private static boolean isInsideSubtree(UUID folderId, UUID targetId, List<DocumentFolder> folders) {
        Map<UUID, UUID> parentOfFolder = new HashMap<>();
        for (DocumentFolder candidate : folders) {
            parentOfFolder.put(candidate.getId(), candidate.getParentId());
        }
        UUID ancestorId = targetId;
        int steps = 0;
        while (ancestorId != null && steps <= folders.size()) {
            if (ancestorId.equals(folderId)) {
                return true;
            }
            ancestorId = parentOfFolder.get(ancestorId);
            steps++;
        }
        return false;
    }

    /**
     * Whether a sibling holds the name. On create no folder is left out; on rename the folder
     * itself is.
     */
    private boolean isNameTaken(UUID organizationId, UUID parentId, String name, UUID exceptFolderId) {
        if (exceptFolderId == null) {
            return documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCase(organizationId,
                    parentId, name);
        }
        return documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                parentId, name, exceptFolderId);
    }

    /**
     * Whether a save failed on the sibling name index. The first constraint violation among the
     * causes names the index that refused the save.
     */
    private static boolean isNameIndexViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return DocumentFolderConstant.NAME_UNIQUE_INDEX.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }
}
