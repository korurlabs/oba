package com.korur.oba.apps.drive.document.service.impl;

// 1. Framework-level
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.drive.document.constant.service.DocumentServiceLogConstant.*;

import com.korur.oba.apps.drive.core.constant.DocumentFileConstant;
import com.korur.oba.apps.drive.core.dto.internal.StoredDocumentFilesInternal;
import com.korur.oba.apps.drive.core.helper.DocumentFileStorage;
import com.korur.oba.apps.drive.document.dto.request.DocumentCreateRequest;
import com.korur.oba.apps.drive.document.dto.request.DocumentUpdateRequest;
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.drive.document.entity.Document;
import com.korur.oba.apps.drive.document.enums.DocumentEditorSaveOutcome;
import com.korur.oba.apps.drive.document.enums.DocumentEntityType;
import com.korur.oba.apps.drive.document.enums.DocumentKind;
import com.korur.oba.apps.drive.document.helper.DocumentAccessHelper;
import com.korur.oba.apps.drive.document.helper.DocumentEditorConfigHelper;
import com.korur.oba.apps.drive.document.mapper.DocumentMapperHelper;
import com.korur.oba.apps.drive.document.repository.DocumentRepository;
import com.korur.oba.apps.drive.document.service.DocumentService;
import com.korur.oba.apps.drive.document.validator.DocumentValidator;
import com.korur.oba.apps.drive.folder.dto.request.DocumentFolderAssignRequest;
import com.korur.oba.apps.drive.folder.service.DocumentFolderQueryService;
import com.korur.oba.apps.drive.template.entity.DocumentTemplate;
import com.korur.oba.apps.drive.template.service.DocumentTemplateQueryService;
import com.korur.oba.apps.drive.template.validator.DocumentTemplateValidator;
import com.korur.oba.apps.otak.mail.entity.Mail;
import com.korur.oba.apps.otak.mail.service.MailQueryService;
import com.korur.oba.connect.eurooffice.client.EuroOfficeClient;
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeCallback;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeEditedFile;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.legalentity.service.LegalEntityQueryService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentContent;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentService;

/**
 * Purpose:
 * Implements the writes to documents. The contract is on {@link DocumentService}; this class
 * documents how each write is carried out.
 *
 * Bigger picture:
 * Every refusal (owner access, legal entity, folder, template) happens before a blob is uploaded, so a
 * refused request changes neither the database nor Blob Storage. Blob Storage takes no part
 * in the transaction, so files follow the fixed order of the template service: upload new
 * blobs, write and flush the row, delete the new blobs again if that write fails, and delete
 * the old blobs only once no row points at them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-22
 * @updated 2026-12-24
 * @see com.korur.oba.apps.drive.document.service.DocumentQueryService
 */
@Service
@RequiredArgsConstructor
public class DocumentServiceImpl implements DocumentService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentServiceImpl.class);

    private final DocumentRepository documentRepository;
    private final DocumentValidator documentValidator;
    private final DocumentTemplateValidator documentTemplateValidator;
    private final DocumentMapperHelper documentMapperHelper;
    private final DocumentFileStorage documentFileStorage;
    private final DocumentTemplateQueryService documentTemplateQueryService;
    private final LegalEntityQueryService legalEntityQueryService;
    private final ResourceAccessQueryService resourceAccessQueryService;
    private final MailQueryService mailQueryService;
    private final AttachmentService attachmentService;
    private final LoggingService loggingService;
    private final DocumentFolderQueryService documentFolderQueryService;
    private final DocumentAccessHelper documentAccessHelper;
    private final TransactionTemplate transactionTemplate;
    private final DocumentEditorConfigHelper documentEditorConfigHelper;
    private final EuroOfficeClient euroOfficeClient;

    /**
     * Purpose:
     * Creates the document after checking the owner, the legal entity, the folder and the template.
     *
     * Bigger picture:
     * Steps: WRITE on the owner, the legal entity, the folder, the template and whether it serves
     * that legal entity (all before any blob), copy the template's files when it has both, save
     * and flush the row, and remove the copies again if that write fails.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-22
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller, recorded as creator and last editor
     * @param request        the owner, legal entity, fields, optional template and optional folder
     * @return the created document
     */
    @Override
    @Transactional
    public DocumentDetailResponse create(UUID organizationId, User user, DocumentCreateRequest request) {
        verifyOwner(user, organizationId, request.entityType(), request.entityId(), ResourceAccessAction.WRITE);
        legalEntityQueryService.getEntity(organizationId, request.legalEntityId());
        verifyFolder(organizationId, request.folderId());
        DocumentTemplate template = request.templateId() == null
                ? null
                : documentTemplateQueryService.getEntity(organizationId, request.templateId());
        if (template != null) {
            // A signature belongs in a mail's body, never in a document of a relation.
            documentTemplateValidator.ensureNotSignature(template);
            documentTemplateValidator.ensureUsableByLegalEntity(template, request.legalEntityId());
        }

        // A template without files gives a document without files; it receives them by upload.
        StoredDocumentFilesInternal copied = template != null && template.isReady()
                ? documentFileStorage.copy(template.getHtmlBlobUrl(), template.getPdfBlobUrl())
                : null;

        Document document = Document.builder()
                .organizationId(organizationId)
                .entityType(request.entityType())
                .entityId(request.entityId())
                .legalEntityId(request.legalEntityId())
                .templateId(request.templateId())
                .folderId(request.folderId())
                .title(request.title().trim())
                .type(request.type())
                .language(request.language())
                .htmlBlobUrl(copied == null ? null : copied.htmlUrl())
                .pdfBlobUrl(copied == null ? null : copied.pdfUrl())
                .createdById(user.getId())
                .updatedById(user.getId())
                .build();
        document = saveOrRemoveNewBlobs(document, copied);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DOCUMENT_CREATED, document.getId(), organizationId,
                request.templateId(), user.getId());

        return documentMapperHelper.toDetailResponse(organizationId, document);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void verifyUploadAccess(UUID organizationId, User user, UUID folderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, VERIFYING_UPLOAD_ACCESS, organizationId, folderId);
        // The library's rule comes first, so a caller without Drive access learns nothing about folders
        documentAccessHelper.verifyLibraryAccess(user, organizationId, ResourceAccessAction.WRITE);
        // The folder must be one of the organization; no folder files the document at the root
        verifyFolder(organizationId, folderId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, UPLOAD_ACCESS_VERIFIED, organizationId, folderId);
    }

    /**
     * {@inheritDoc}
     *
     * Runs outside a transaction, so no database connection is held while a large file streams; every
     * check runs before the upload, and the row and its response get one short transaction.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DocumentDetailResponse upload(UUID organizationId, User user, UUID folderId, String title,
                                         MultipartFile file) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, UPLOADING_FILE_DOCUMENT, organizationId, folderId);

        // Access to the library and the folder come first
        verifyUploadAccess(organizationId, user, folderId);
        // The file must be there and within the size limit
        documentValidator.ensureUploadableFile(file);
        // The name the user downloads the file under, without a path or control characters
        String fileName = documentFileStorage.cleanFileName(file.getOriginalFilename());
        documentValidator.ensureUploadFileName(fileName);
        // Without a title the document is called after its file
        String documentTitle = selectTitle(title, fileName);
        documentValidator.ensureUploadTitle(documentTitle);

        // Every check passed, so the file is streamed to Blob Storage
        String fileUrl = documentFileStorage.storeFile(file, fileName);
        Document document = Document.builder()
                .organizationId(organizationId)
                .kind(DocumentKind.FILE)
                .folderId(folderId)
                .title(documentTitle)
                .fileBlobUrl(fileUrl)
                .fileName(fileName)
                .contentType(documentFileStorage.resolveContentType(fileName))
                .fileSize(file.getSize())
                .createdById(user.getId())
                .updatedById(user.getId())
                .build();
        // The row and its response in one short transaction; a failed write leaves no blob behind
        DocumentDetailResponse response = saveFileDocumentOrRemoveBlob(organizationId, document, fileUrl);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FILE_DOCUMENT_UPLOADED, response.id(), organizationId,
                folderId, file.getSize(), user.getId());

        return response;
    }

    /**
     * {@inheritDoc}
     *
     * Full replace of the four fields; the legal entity is checked before the write.
     */
    @Override
    @Transactional
    public DocumentDetailResponse update(UUID organizationId, User user, UUID documentId,
                                         DocumentUpdateRequest request) {
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        documentAccessHelper.verifyAccess(user, organizationId, document, ResourceAccessAction.WRITE);
        // A FILE document has none of the four fields
        documentValidator.ensureHtmlKind(document);
        legalEntityQueryService.getEntity(organizationId, request.legalEntityId());

        document.setTitle(request.title().trim());
        document.setType(request.type());
        document.setLanguage(request.language());
        document.setLegalEntityId(request.legalEntityId());
        document.setUpdatedById(user.getId());
        // Flushed here so the response carries the new last-change time.
        document = documentRepository.saveAndFlush(document);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DOCUMENT_UPDATED, documentId, organizationId, user.getId());

        return documentMapperHelper.toDetailResponse(organizationId, document);
    }

    /**
     * Purpose:
     * Files the document in the folder, or at the root, after the document, owner and folder checks.
     *
     * Bigger picture:
     * Steps: the document, WRITE on its owner, the folder within the organization, then the new
     * folder and last editor. Filing it where it already is still saves, so the answer is the same.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller, recorded as last editor
     * @param documentId     the document
     * @param request        the folder, or null for the root
     * @return the updated document
     */
    @Override
    @Transactional
    public DocumentDetailResponse assignFolder(UUID organizationId, User user, UUID documentId,
                                               DocumentFolderAssignRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ASSIGNING_FOLDER, documentId, request.folderId());

        // The document, only when it belongs to the organization
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);

        // Filing changes the document, so the caller needs WRITE on it, as for an update
        documentAccessHelper.verifyAccess(user, organizationId, document, ResourceAccessAction.WRITE);

        // The folder must be one of the organization; no folder files the document at the root
        verifyFolder(organizationId, request.folderId());

        // File it and record the caller as last editor
        document.setFolderId(request.folderId());
        document.setUpdatedById(user.getId());

        // Flushed here so the response carries the new last-change time
        document = documentRepository.saveAndFlush(document);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FOLDER_ASSIGNED, documentId, request.folderId(),
                user.getId());
        return documentMapperHelper.toDetailResponse(organizationId, document);
    }

    /**
     * {@inheritDoc}
     *
     * The access check runs before the upload, so a refused request stores no blob. The old
     * blobs go only after the row points at the new ones; a failed delete leaves a logged orphan.
     */
    @Override
    @Transactional
    public DocumentDetailResponse replaceFiles(UUID organizationId, User user, UUID documentId, MultipartFile html,
                                               MultipartFile pdf) {
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        documentAccessHelper.verifyAccess(user, organizationId, document, ResourceAccessAction.WRITE);
        // A FILE document holds one stored file, not an HTML and a PDF
        documentValidator.ensureHtmlKind(document);

        String oldHtmlUrl = document.getHtmlBlobUrl();
        String oldPdfUrl = document.getPdfBlobUrl();
        StoredDocumentFilesInternal stored = documentFileStorage.store(html, pdf);

        document.setHtmlBlobUrl(stored.htmlUrl());
        document.setPdfBlobUrl(stored.pdfUrl());
        document.setUpdatedById(user.getId());
        document = saveOrRemoveNewBlobs(document, stored);
        documentFileStorage.deleteQuietly(oldHtmlUrl, oldPdfUrl);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DOCUMENT_FILES_REPLACED, documentId, organizationId,
                user.getId());

        return documentMapperHelper.toDetailResponse(organizationId, document);
    }

    /**
     * {@inheritDoc}
     *
     * Runs outside a transaction, so no database connection is held while the edited file streams from the
     * editor server into Blob Storage; the row changes in one short transaction that checks the key again.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DocumentEditorSaveOutcome saveEditedFile(UUID organizationId, UUID documentId,
                                                    EuroOfficeCallback callback) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, SAVING_EDITED_FILE, documentId, organizationId,
                callback.status());

        // Only a finished edit or a forced save carries a file; every other status is logged and acknowledged
        if (!isFileToStore(documentId, callback.status())) {
            return DocumentEditorSaveOutcome.ACKNOWLEDGED;
        }
        // The edited file replaces the stored one; a failure is logged and answered so the editor keeps the edits
        DocumentEditorSaveOutcome outcome = storeEditedFileOrFail(organizationId, documentId, callback);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_SAVE_ANSWERED, documentId, outcome);
        return outcome;
    }

    /**
     * {@inheritDoc}
     *
     * The row is deleted and flushed before the blobs, so a failed delete keeps them. The
     * snapshots hold blobs of their own, so removing the document's blobs never breaks one.
     */
    @Override
    @Transactional
    public void delete(UUID organizationId, User user, UUID documentId) {
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        documentAccessHelper.verifyAccess(user, organizationId, document, ResourceAccessAction.DELETE);
        String htmlUrl = document.getHtmlBlobUrl();
        String pdfUrl = document.getPdfBlobUrl();
        String fileUrl = document.getFileBlobUrl();

        documentRepository.delete(document);
        documentRepository.flush();
        // An HTML document holds the first two blobs, a FILE document the last; the missing ones are null
        documentFileStorage.deleteQuietly(htmlUrl, pdfUrl, fileUrl);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DOCUMENT_DELETED, documentId, organizationId);
    }

    /**
     * {@inheritDoc}
     *
     * Order: the entity type, the document within the organization and READ on its owner, its
     * PDF, the mail within the organization and of the same relation; then
     * {@link AttachmentService#storeDocumentSnapshot} checks WRITE on the mail (ADMIN, outreach
     * not sent) and the duplicate rule before it uploads the bytes under a new blob name.
     */
    @Override
    @Transactional
    public AttachmentResponse attachTo(User user, UUID organizationId, UUID documentId, StorageEntityType entityType,
                                       UUID entityId) {
        documentValidator.ensureAttachableEntityType(documentId, entityType);
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        documentAccessHelper.verifyAccess(user, organizationId, document, ResourceAccessAction.READ);
        // A snapshot is the PDF of a relation's document; a FILE document has neither
        documentValidator.ensureHtmlKind(document);
        documentValidator.ensureHasPdf(document);
        // The mail is the owner of the new attachment, so another organization's mail answers 403 through
        // the access check, as an upload to it does, before the lookup within the organization could say 404.
        resourceAccessQueryService.verifyResourceAccess(user, organizationId, ResourceAccessType.MAIL, entityId,
                ResourceAccessAction.READ);
        Mail mail = mailQueryService.getEntity(organizationId, entityId);
        documentValidator.ensureSameRelation(document, entityId, mail.getRelationId());

        byte[] pdf = documentFileStorage.readPdf(document.getPdfBlobUrl());
        AttachmentContent content = new AttachmentContent(document.getTitle() + DocumentFileConstant.PDF_EXTENSION,
                MediaType.APPLICATION_PDF_VALUE, pdf);
        AttachmentResponse attachment = attachmentService.storeDocumentSnapshot(user, organizationId, entityType,
                entityId, content, documentId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DOCUMENT_ATTACHED, documentId, organizationId, entityType,
                entityId, attachment.id(), user.getId());

        return attachment;
    }

    /**
     * {@inheritDoc}
     *
     * One DELETE for all rows, then the blobs, best effort. The database sets document_id of
     * their snapshots to null; mail snapshots are removed with their mails by the owner's domain.
     */
    @Override
    @Transactional
    public void deleteDocumentsByEntity(DocumentEntityType entityType, UUID entityId) {
        List<Document> documents = documentRepository.findByEntityTypeAndEntityId(entityType, entityId);
        if (documents.isEmpty()) {
            return;
        }
        documentRepository.deleteAllInBatch(documents);
        for (Document document : documents) {
            documentFileStorage.deleteQuietly(document.getHtmlBlobUrl(), document.getPdfBlobUrl());
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DOCUMENTS_DELETED_BY_ENTITY, documents.size(), entityType,
                entityId);
    }

    /**
     * Checks the caller's access to the owner with the rules of its access type.
     */
    private void verifyOwner(User user, UUID organizationId, DocumentEntityType entityType, UUID entityId,
                             ResourceAccessAction action) {
        resourceAccessQueryService.verifyResourceAccess(user, organizationId, entityType.getResourceAccessType(),
                entityId, action);
    }

    /**
     * Purpose:
     * Checks that a folder to file a document in, when given, is a folder of the organization.
     *
     * Bigger picture:
     * A folder of another organization answers 404 like a missing one, so no guessed id leaks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param folderId       the folder, or null for the root of the library
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 for a
     *         missing folder or one of another organization
     */
    private void verifyFolder(UUID organizationId, UUID folderId) {
        if (folderId == null) {
            return;
        }
        documentFolderQueryService.getEntity(organizationId, folderId);
    }

    /**
     * Purpose:
     * Chooses the title of an uploaded file: the given one, trimmed, or else the file name.
     *
     * Bigger picture:
     * A library moved in from elsewhere knows its files by name, so the name is the natural title.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private String selectTitle(String title, String fileName) {
        if (title == null || title.isBlank()) {
            return fileName;
        }
        return title.trim();
    }

    /**
     * Purpose:
     * Saves and maps a new FILE document in one transaction; on failure deletes its blob and re-throws.
     *
     * Bigger picture:
     * The upload runs outside a transaction, so this short one is the only time it holds a database
     * connection. Without the cleanup a failed write would leave a blob no row points at.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private DocumentDetailResponse saveFileDocumentOrRemoveBlob(UUID organizationId, Document document,
                                                                String fileUrl) {
        try {
            return transactionTemplate.execute((TransactionStatus status) ->
                    documentMapperHelper.toDetailResponse(organizationId, documentRepository.saveAndFlush(document)));
        } catch (RuntimeException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FILE_DOCUMENT_SAVE_FAILED_CLEANUP, e, fileUrl);
            documentFileStorage.deleteQuietly(fileUrl);
            throw e;
        }
    }

    /**
     * Saves and flushes the row; when that fails, deletes the blobs no row will point at and
     * re-throws, so the request fails without an orphan.
     *
     * @param document the row to write
     * @param newFiles the blobs uploaded for it in this request, or null when none were
     * @return the saved row
     */
    private Document saveOrRemoveNewBlobs(Document document, StoredDocumentFilesInternal newFiles) {
        try {
            return documentRepository.saveAndFlush(document);
        } catch (RuntimeException e) {
            if (newFiles != null) {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FILE_SAVE_FAILED_CLEANUP, e, newFiles.htmlUrl(),
                        newFiles.pdfUrl());
                documentFileStorage.deleteQuietly(newFiles.htmlUrl(), newFiles.pdfUrl());
            }
            throw e;
        }
    }

    /**
     * Purpose:
     * Tells whether a callback status carries an edited file to store, and logs the statuses that do not.
     *
     * Bigger picture:
     * Status 1 (still editing) and 4 (closed without changes) need nothing. Status 3 and 7 are the editor's
     * own save errors, logged at error level; its changes stay with the editor server, so Oba has nothing to
     * store. An unknown status carries no file either, and is logged at error level so it is seen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private boolean isFileToStore(UUID documentId, int status) {
        switch (status) {
            case EuroOfficeConstant.CALLBACK_STATUS_READY_FOR_SAVING,
                 EuroOfficeConstant.CALLBACK_STATUS_FORCE_SAVED -> {
                return true;
            }
            case EuroOfficeConstant.CALLBACK_STATUS_EDITING -> {
                loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, EDITOR_STILL_EDITING, documentId);
                return false;
            }
            case EuroOfficeConstant.CALLBACK_STATUS_CLOSED_UNCHANGED -> {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EDITOR_CLOSED_UNCHANGED, documentId);
                return false;
            }
            case EuroOfficeConstant.CALLBACK_STATUS_SAVE_ERROR,
                 EuroOfficeConstant.CALLBACK_STATUS_FORCE_SAVE_ERROR -> {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITOR_REPORTED_SAVE_ERROR, documentId, status);
                return false;
            }
            default -> {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITOR_STATUS_UNKNOWN, documentId, status);
                return false;
            }
        }
    }

    /**
     * Purpose:
     * Stores the edited file as the document's new file and records the last editor, or answers why not.
     *
     * Bigger picture:
     * Checks first, then the fetch from the editor's file cache into a temporary file, the upload as a new
     * blob, and the row change in a short transaction that checks the key again, so a save that landed in
     * between is never overwritten. The new blob is deleted when the row change fails, the old one only
     * after the row points at the new one. A document deleted during the session is acknowledged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private DocumentEditorSaveOutcome storeEditedFileOrFail(UUID organizationId, UUID documentId,
                                                            EuroOfficeCallback callback) {
        try {
            Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
            documentValidator.ensureCurrentFileVersion(documentId,
                    documentEditorConfigHelper.findDocumentKey(document), callback.key());
            UUID lastEditorId = documentValidator.ensureLastEditorKnown(organizationId, documentId, callback.users());
            String oldFileUrl = document.getFileBlobUrl();

            EuroOfficeEditedFile editedFile = euroOfficeClient.downloadEditedFile(callback.url());
            String newFileUrl;
            try {
                newFileUrl = documentFileStorage.storeFile(new FileSystemResource(editedFile.file()),
                        editedFile.size(), document.getFileName());
            } finally {
                try {
                    editedFile.close();
                } catch (IOException e) {
                    // The file is stored or refused already; a leftover temporary file is logged for cleanup
                    loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_TEMP_NOT_DELETED, e, documentId);
                }
            }

            try {
                transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
                    Document current = documentValidator.ensureDocumentExists(organizationId, documentId);
                    documentValidator.ensureCurrentFileVersion(documentId,
                            documentEditorConfigHelper.findDocumentKey(current), callback.key());
                    current.setFileBlobUrl(newFileUrl);
                    current.setFileSize(editedFile.size());
                    current.setUpdatedById(lastEditorId);
                    documentRepository.saveAndFlush(current);
                });
            } catch (RuntimeException e) {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_SAVE_FAILED_CLEANUP, e, documentId,
                        newFileUrl);
                documentFileStorage.deleteQuietly(newFileUrl);
                throw e;
            }
            documentFileStorage.deleteQuietly(oldFileUrl);

            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_SAVED, documentId, organizationId,
                    editedFile.size(), lastEditorId);
            return DocumentEditorSaveOutcome.SAVED;
        } catch (NotFoundException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_DOCUMENT_GONE, documentId, organizationId);
            return DocumentEditorSaveOutcome.ACKNOWLEDGED;
        } catch (ApplicationException e) {
            // Logged with its reason where it was thrown; the error level marks edits that were not stored
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_SAVE_REFUSED, documentId, e.getErrorCode());
            return DocumentEditorSaveOutcome.FAILED;
        } catch (RuntimeException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, EDITED_FILE_SAVE_FAILED, e, documentId);
            return DocumentEditorSaveOutcome.FAILED;
        }
    }
}
