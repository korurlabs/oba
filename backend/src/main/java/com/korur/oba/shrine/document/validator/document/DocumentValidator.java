package com.korur.oba.shrine.document.validator.document;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.common.DocumentFileConstant;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.constant.document.DocumentEditorConstant;
import com.korur.oba.shrine.document.constant.document.DocumentExceptionLogConstant;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.repository.document.DocumentRepository;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;

/**
 * Business rules of documents that a request annotation can not check: the lookup within the
 * organization, the actions only an HTML document has, and the conditions of a PDF snapshot on a mail. Each failure is a client
 * error, logged at warn level and thrown as a business exception for the global handler.
 *
 * Callers: {@link com.korur.oba.shrine.document.service.document.impl.DocumentServiceImpl}
 * and {@link com.korur.oba.shrine.document.service.document.impl.DocumentQueryServiceImpl}.
 */
@Component
@RequiredArgsConstructor
public class DocumentValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentValidator.class);

    private final DocumentRepository documentRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures the organization has the document and returns it. A document of another
     * organization answers the same not found as a missing one.
     *
     * @param organizationId the organization the caller acts in
     * @param documentId     the document
     * @return the document, a managed entity of the caller's transaction
     * @throws NotFoundException {@link ExceptionDomainDocumentError#NOT_DOCUMENT_FOUND} (DOC_NOT_002)
     */
    public Document ensureDocumentExists(UUID organizationId, UUID documentId) {
        return documentRepository.findByIdAndOrganizationId(documentId, organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.DOCUMENT_NOT_FOUND,
                            documentId, organizationId);
                    return new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOUND,
                            Map.of(DocumentConstant.FIELD_DOCUMENT_ID, documentId));
                });
    }

    /**
     * Purpose:
     * Ensures the document is an HTML document before an action that only an HTML document has.
     *
     * Bigger picture:
     * A FILE document is one stored file without fields, an owner or a PDF, so editing its fields,
     * replacing its HTML and PDF or attaching it to a mail is refused. Moving and deleting stay open.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param document the document of the organization, after the access check
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_ACTION_NOT_ALLOWED_FOR_KIND} (DOC_VAL_007)
     */
    public void ensureHtmlKind(Document document) {
        if (document.getKind() != DocumentKind.HTML) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.ACTION_REFUSED_FOR_KIND,
                    document.getId(), document.getKind());
            throw new ValidationException(ExceptionDomainDocumentError.VAL_ACTION_NOT_ALLOWED_FOR_KIND);
        }
    }

    /**
     * Ensures the parent of a snapshot is a mail. {@link StorageEntityType} is shared with
     * every app, so a request could otherwise put a document on a Kazan ticket.
     *
     * @param documentId the document, for the log line
     * @param entityType the kind of parent from the request
     * @throws ValidationException {@link ExceptionValidationError#VALIDATION} with the field entityType
     */
    public void ensureAttachableEntityType(UUID documentId, StorageEntityType entityType) {
        if (entityType != StorageEntityType.MAIL) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.ENTITY_TYPE_NOT_ATTACHABLE,
                    documentId, entityType);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(DocumentConstant.FIELD_ENTITY_TYPE, DocumentConstant.ENTITY_TYPE_NOT_ATTACHABLE_MESSAGE));
        }
    }

    /**
     * Ensures the document has its PDF, which is what the snapshot copies.
     *
     * @param document the document of the organization
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_DOCUMENT_WITHOUT_PDF} (DOC_VAL_003)
     */
    public void ensureHasPdf(Document document) {
        if (document.getPdfBlobUrl() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.DOCUMENT_WITHOUT_PDF,
                    document.getId());
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_WITHOUT_PDF,
                    Map.of(DocumentConstant.FIELD_DOCUMENT_ID, DocumentConstant.DOCUMENT_WITHOUT_PDF_MESSAGE));
        }
    }

    /**
     * Ensures the mail belongs to the relation that owns the document, so a relation never
     * receives another relation's document.
     *
     * @param document       the document, owned by a relation
     * @param mailId         the mail, for the log line
     * @param mailRelationId the relation of the mail
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_DOCUMENT_OTHER_RELATION} (DOC_VAL_004)
     */
    public void ensureSameRelation(Document document, UUID mailId, UUID mailRelationId) {
        if (!document.getEntityId().equals(mailRelationId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.MAIL_OF_OTHER_RELATION,
                    document.getId(), mailId, document.getEntityId(), mailRelationId);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_OTHER_RELATION,
                    Map.of(DocumentConstant.FIELD_ENTITY_ID, DocumentConstant.MAIL_OF_OTHER_RELATION_MESSAGE));
        }
    }

    /**
     * Purpose:
     * Ensures an uploaded file is present, not empty and at most {@link DocumentFileConstant#FILE_MAX_BYTES}.
     *
     * Bigger picture:
     * The per-file limit of the upload endpoint, 413 GEN_API_008 like the multipart resolver's refusal;
     * a missing part is GEN_VAL_001. Neither the content nor the file name is logged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    public void ensureUploadableFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.UPLOAD_FILE_MISSING);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(DocumentFileConstant.PART_FILE, DocumentFileConstant.FILE_REQUIRED_MESSAGE));
        }
        if (file.getSize() > DocumentFileConstant.FILE_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.UPLOAD_FILE_TOO_LARGE,
                    file.getSize(), DocumentFileConstant.FILE_MAX_BYTES);
            throw new ApplicationException(HttpStatus.PAYLOAD_TOO_LARGE, ExceptionApiError.FILE_TOO_LARGE,
                    Map.of(DocumentFileConstant.FIELD_LIMIT_BYTES, DocumentFileConstant.FILE_MAX_BYTES));
        }
    }

    /**
     * Purpose:
     * Ensures the cleaned name of an uploaded file is not blank and fits its column (GEN_VAL_001).
     *
     * Bigger picture:
     * The file is downloaded under this name, so a file without one is refused, not given a made-up one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    public void ensureUploadFileName(String fileName) {
        if (fileName.isBlank() || fileName.length() > DocumentFileConstant.FILE_NAME_MAX_LENGTH) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.UPLOAD_FILE_NAME_REFUSED,
                    fileName.length());
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(DocumentFileConstant.PART_FILE, DocumentFileConstant.FILE_NAME_MESSAGE));
        }
    }

    /**
     * Purpose:
     * Ensures the title of an uploaded file fits its column of 255 characters (GEN_VAL_001).
     *
     * Bigger picture:
     * The title defaults to the file name, so a FILE document allows more than an HTML document's 200.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    public void ensureUploadTitle(String title) {
        if (title.length() > DocumentFileConstant.FILE_TITLE_MAX_LENGTH) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.UPLOAD_TITLE_TOO_LONG,
                    title.length(), DocumentFileConstant.FILE_TITLE_MAX_LENGTH);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(DocumentConstant.FIELD_TITLE, DocumentFileConstant.FILE_TITLE_SIZE_MESSAGE));
        }
    }

    /**
     * Purpose:
     * Ensures the editor server is configured before an editor session is offered (DOC_STA_005).
     *
     * Bigger picture:
     * Without its addresses or a usable shared secret no config can be signed, so the client gets a
     * fixed 409 instead of a server error at signing time; the reason is in the startup log.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param documentId the document, for the log line
     * @param properties the editor integration's settings
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_EDITOR_NOT_CONFIGURED}
     */
    public void ensureEditorConfigured(UUID documentId, EuroOfficeProperties properties) {
        if (!properties.isConfigured()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.EDITOR_NOT_CONFIGURED,
                    documentId);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_EDITOR_NOT_CONFIGURED);
        }
    }

    /**
     * Purpose:
     * Ensures the document opens in the editor: a stored Word or Excel file within the size limit
     * (DOC_VAL_008).
     *
     * Bigger picture:
     * The editor converts only the formats it is set up for, and a larger file would be held by the
     * editor server and saved back through a request of the same size. An HTML document has no
     * stored file of its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param document     the document, after the access check
     * @param fileType     the lower-case extension of its file name, empty without one
     * @param maxFileBytes the largest file the editor takes
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_DOCUMENT_NOT_EDITABLE}
     */
    public void ensureEditableInOffice(Document document, String fileType, long maxFileBytes) {
        if (document.getKind() != DocumentKind.FILE
                || document.getFileBlobUrl() == null
                || !DocumentEditorConstant.DOCUMENT_TYPE_BY_FILE_TYPE.containsKey(fileType)
                || document.getFileSize() == null
                || document.getFileSize() > maxFileBytes) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.DOCUMENT_NOT_EDITABLE,
                    document.getId(), document.getKind(), fileType, document.getFileSize(), maxFileBytes);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_EDITABLE);
        }
    }

    /**
     * Purpose:
     * Ensures an edited file belongs to the stored file's version: the callback's key equals the document's
     * current key (DOC_STA_006).
     *
     * Bigger picture:
     * Every saved file gets a new key, so a callback of an older session must not overwrite a newer file.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param documentId  the document, for the log line
     * @param currentKey  the key of the stored file
     * @param callbackKey the key the editing session was opened with
     * @throws ConflictException {@link ExceptionDomainDocumentError#STA_DOCUMENT_EDITED_FILE_STALE}
     */
    public void ensureCurrentFileVersion(UUID documentId, String currentKey, String callbackKey) {
        if (callbackKey == null || !callbackKey.equals(currentKey)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.EDITED_FILE_STALE,
                    documentId, callbackKey, currentKey);
            throw new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_EDITED_FILE_STALE);
        }
    }

    /**
     * Purpose:
     * Ensures a save callback names a member of the organization as the last editor, and returns that
     * member's id (DOC_VAL_009).
     *
     * Bigger picture:
     * The editor lists the editors with the last one first; the save is recorded under that member, so a
     * value that is not a member of this organization is refused. The value itself is not logged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization of the callback
     * @param documentId     the document, for the log line
     * @param users          the editors the callback names
     * @return the id of the last editor
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_DOCUMENT_EDITOR_UNKNOWN}
     */
    public UUID ensureLastEditorKnown(UUID organizationId, UUID documentId, List<String> users) {
        if (users == null || users.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.EDITOR_NOT_MEMBER,
                    documentId, organizationId);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_EDITOR_UNKNOWN);
        }
        UUID lastEditorId;
        try {
            lastEditorId = UUID.fromString(users.get(0));
        } catch (IllegalArgumentException e) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.EDITOR_NOT_MEMBER,
                    documentId, organizationId);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_EDITOR_UNKNOWN);
        }
        if (organizationMemberQueryService.findMember(organizationId, lastEditorId).isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DocumentExceptionLogConstant.EDITOR_NOT_MEMBER,
                    documentId, organizationId);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_EDITOR_UNKNOWN);
        }
        return lastEditorId;
    }
}
