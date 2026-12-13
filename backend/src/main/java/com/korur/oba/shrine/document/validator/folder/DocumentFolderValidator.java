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
 * Purpose:
 * Holds the business rules of document folders that a request annotation can not check,
 * because they need the database.
 *
 * Bigger picture:
 * The folder services call each rule as one step. Each method throws a business exception that
 * the global exception handler turns into the error response, and runs inside the caller's
 * transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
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
     * Purpose:
     * Ensures the organization has the folder and returns it. A folder of another organization
     * answers the same not found as a missing one, so its id reveals nothing to another tenant.
     *
     * Bigger picture:
     * This is the single lookup of one folder by id, so no read or write can reach a folder of
     * another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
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
     * Purpose:
     * Ensures no other folder under the same parent has the name, case ignored, while the folder
     * being renamed may keep its name or change its case.
     *
     * Bigger picture:
     * Keeps every folder path unambiguous, and two requests that race past this check are stopped
     * by the unique index through {@link #ensureNameFreeOnSave}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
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
     * Purpose:
     * Turns a save that failed on the sibling name index into the same refusal as
     * {@link #ensureNameFree}, and leaves any other failure to the caller, which re-throws it.
     *
     * Bigger picture:
     * Covers the request that loses a race for a name between the check and the save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param exception      the failure of the save
     * @param organizationId the organization the caller acts in
     * @param parentId       the parent of the folder; null for the root level
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_FOLDER_NAME_TAKEN}
     *         (DOC_STA_003) when the unique index refused the name
     */
    public void ensureNameFreeOnSave(DataIntegrityViolationException exception, UUID organizationId, UUID parentId) {
        String constraintName = findViolatedConstraint(exception);
        if (DocumentFolderConstant.NAME_UNIQUE_INDEX.equalsIgnoreCase(constraintName)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentFolderExceptionLogConstant.FOLDER_NAME_TAKEN,
                    parentId, organizationId);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN);
        }
    }

    /**
     * Purpose:
     * Ensures the folder fits under the new parent: the parent is not the folder itself or one of
     * its own subfolders, and no folder under the new parent has its name, case ignored.
     *
     * Bigger picture:
     * A move into the own subtree would make a loop that no longer reaches the root. The tree has
     * no depth limit, and the parent, when given, is already known to be a folder of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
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
     * Purpose:
     * Ensures the folder holds no subfolder and no document, so a delete never loses either.
     *
     * Bigger picture:
     * A delete that races past this check is stopped by a foreign key, see
     * {@link #ensureFolderEmptyOnDelete}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization the caller acts in
     * @param folderId       the folder to delete
     * @param holdsDocuments whether a document is filed directly in the folder
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_FOLDER_NOT_EMPTY}
     *         (DOC_STA_004) when the folder holds a subfolder or a document
     */
    public void ensureFolderEmpty(UUID organizationId, UUID folderId, boolean holdsDocuments) {
        if (holdsDocuments || documentFolderRepository.existsByOrganizationIdAndParentId(organizationId, folderId)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentFolderExceptionLogConstant.FOLDER_NOT_EMPTY,
                    folderId, organizationId);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NOT_EMPTY);
        }
    }

    /**
     * Purpose:
     * Turns a delete that failed on a foreign key into the same refusal as
     * {@link #ensureFolderEmpty}, and leaves any other failure to the caller, which re-throws it.
     *
     * Bigger picture:
     * Covers another request that filed a document or a subfolder in the folder between the check
     * and the delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param exception      the failure of the delete
     * @param organizationId the organization the caller acts in
     * @param folderId       the folder being deleted
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_FOLDER_NOT_EMPTY}
     *         (DOC_STA_004) when a subfolder or a document still references the folder
     */
    public void ensureFolderEmptyOnDelete(DataIntegrityViolationException exception, UUID organizationId,
                                          UUID folderId) {
        String constraintName = findViolatedConstraint(exception);
        if (DocumentFolderConstant.PARENT_FOREIGN_KEY.equalsIgnoreCase(constraintName)
                || DocumentFolderConstant.DOCUMENT_FOLDER_FOREIGN_KEY.equalsIgnoreCase(constraintName)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentFolderExceptionLogConstant.FOLDER_NOT_EMPTY,
                    folderId, organizationId);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NOT_EMPTY);
        }
    }

    /**
     * Purpose:
     * Tells whether the target lies on or below the folder, by walking from the target up through
     * its ancestors; the root level (null) lies below no folder.
     *
     * Bigger picture:
     * The walk stops after as many steps as there are folders, so a loop already in the data can
     * not hang the request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId the folder to move
     * @param targetId the new parent, or null for the root level
     * @param folders  every folder of the organization
     * @return true when the target is the folder or one of its subfolders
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
     * Purpose:
     * Tells whether a sibling holds the name, leaving out the folder itself on rename.
     *
     * Bigger picture:
     * Picks the repository query that fits a create or a rename, so the rule reads as one step.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization the caller acts in
     * @param parentId       the parent; null for the root level
     * @param name           the trimmed name
     * @param exceptFolderId the folder being renamed, or null on create
     * @return true when a sibling holds the name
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
     * Purpose:
     * Finds the constraint that refused a write: the first constraint violation among the causes
     * names it.
     *
     * Bigger picture:
     * Lets the name and the empty-folder checks each recognise only their own constraint, so a
     * failure on any other constraint is never reported as theirs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param exception the failure of the write
     * @return the constraint name, or null when no cause names a constraint
     */
    private static String findViolatedConstraint(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
            cause = cause.getCause();
        }
        return null;
    }
}
