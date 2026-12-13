package com.korur.oba.shrine.document.validator.folder;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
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
}
