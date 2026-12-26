package com.korur.oba.apps.drive.document.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.InputStreamSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.drive.core.dto.internal.StoredDocumentFilesInternal;
import com.korur.oba.apps.drive.core.enums.DocumentLanguage;
import com.korur.oba.apps.drive.core.enums.DocumentType;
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
import com.korur.oba.apps.drive.document.validator.DocumentValidator;
import com.korur.oba.apps.drive.exception.ExceptionDomainDocumentError;
import com.korur.oba.apps.drive.folder.dto.request.DocumentFolderAssignRequest;
import com.korur.oba.apps.drive.folder.entity.DocumentFolder;
import com.korur.oba.apps.drive.folder.service.DocumentFolderQueryService;
import com.korur.oba.apps.drive.template.entity.DocumentTemplate;
import com.korur.oba.apps.drive.template.repository.DocumentTemplateRepository;
import com.korur.oba.apps.drive.template.service.DocumentTemplateQueryService;
import com.korur.oba.apps.drive.template.validator.DocumentTemplateValidator;
import com.korur.oba.apps.otak.mail.entity.Mail;
import com.korur.oba.apps.otak.mail.service.MailQueryService;
import com.korur.oba.connect.eurooffice.client.EuroOfficeClient;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeCallback;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeEditedFile;
import com.korur.oba.connect.eurooffice.exception.ExceptionDomainEuroOfficeError;
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.legalentity.exception.ExceptionDomainLegalEntityError;
import com.korur.oba.shrine.legalentity.service.LegalEntityQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentContent;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentService;

/**
 * Purpose:
 * Proves the writes of documents: owner access, the legal entity, the folder and the template are checked
 * before any blob or row, and blobs follow the row.
 *
 * Bigger picture:
 * The document service is the only write path of documents, so its order of checks keeps refused requests
 * free of side effects.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class DocumentServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID relationId = UUID.randomUUID();
    private final UUID legalEntityId = UUID.randomUUID();
    private final UUID documentId = UUID.randomUUID();

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentTemplateRepository documentTemplateRepository;

    @Mock
    private DocumentMapperHelper documentMapperHelper;

    @Mock
    private DocumentFileStorage documentFileStorage;

    @Mock
    private DocumentTemplateQueryService documentTemplateQueryService;

    @Mock
    private LegalEntityQueryService legalEntityQueryService;

    @Mock
    private ResourceAccessQueryService resourceAccessQueryService;

    @Mock
    private MailQueryService mailQueryService;

    @Mock
    private AttachmentService attachmentService;

    @Mock
    private DocumentFolderQueryService documentFolderQueryService;

    @Mock
    private OrganizationAccessService organizationAccessService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private EuroOfficeProperties euroOfficeProperties;

    @Mock
    private EuroOfficeJwtHelper euroOfficeJwtHelper;

    @Mock
    private EuroOfficeClient euroOfficeClient;

    @Mock
    private MultipartFile html;

    @Mock
    private MultipartFile pdf;

    private DocumentServiceImpl service;
    private User user;

    /**
     * Purpose:
     * Builds the service on its mocks with the real validators and a caller with an id.
     *
     * Bigger picture:
     * The real validators keep the error codes the production ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() {
        // The real validators run over the mocked repositories, so the error codes are the production ones.
        service = new DocumentServiceImpl(documentRepository, new DocumentValidator(documentRepository, organizationMemberQueryService, loggingService),
                new DocumentTemplateValidator(documentTemplateRepository, loggingService), documentMapperHelper, documentFileStorage, documentTemplateQueryService, legalEntityQueryService,
                resourceAccessQueryService, mailQueryService, attachmentService, loggingService, documentFolderQueryService,
                new DocumentAccessHelper(resourceAccessQueryService, organizationAccessService, appAccessQueryService,
                        loggingService),
                new TransactionTemplate(transactionManager),
                new DocumentEditorConfigHelper(euroOfficeProperties, euroOfficeJwtHelper, loggingService),
                euroOfficeClient);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    private void savesWhatItIsGiven() {
        when(documentRepository.saveAndFlush(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Document stored(String htmlUrl, String pdfUrl) {
        Document document = Document.builder()
                .id(documentId)
                .organizationId(organizationId)
                .entityType(DocumentEntityType.RELATION)
                .entityId(relationId)
                .legalEntityId(legalEntityId)
                .title("Proposal Fabrikam")
                .type(DocumentType.PROPOSAL)
                .language(DocumentLanguage.EN)
                .htmlBlobUrl(htmlUrl)
                .pdfBlobUrl(pdfUrl)
                .createdById(UUID.randomUUID())
                .updatedById(UUID.randomUUID())
                .build();
        when(documentRepository.findByIdAndOrganizationId(documentId, organizationId))
                .thenReturn(Optional.of(document));
        return document;
    }

    /**
     * Purpose:
     * Builds a stored FILE document of the organization, found by its id.
     *
     * Bigger picture:
     * The shape of an imported file: no owner, legal entity, type, language, HTML or PDF.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @return the document
     */
    private Document storedFile() {
        Document document = Document.builder()
                .id(documentId)
                .organizationId(organizationId)
                .kind(DocumentKind.FILE)
                .title("Offerte Fabrikam.docx")
                .fileBlobUrl("https://blob/f.docx")
                .fileName("Offerte Fabrikam.docx")
                .contentType("application/octet-stream")
                .fileSize(1024L)
                .createdById(UUID.randomUUID())
                .updatedById(UUID.randomUUID())
                .build();
        when(documentRepository.findByIdAndOrganizationId(documentId, organizationId))
                .thenReturn(Optional.of(document));
        return document;
    }

    /**
     * Purpose:
     * Builds a create request at the root of the library with an optional template.
     *
     * Bigger picture:
     * Most create tests are about the template, not the folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param templateId the template, or null
     * @return the request
     */
    private DocumentCreateRequest createRequest(UUID templateId) {
        return new DocumentCreateRequest(DocumentEntityType.RELATION, relationId, legalEntityId, "  Proposal  ",
                DocumentType.PROPOSAL, DocumentLanguage.EN, templateId, null);
    }

    /**
     * Purpose:
     * Builds a create request without a template, filed in the given folder.
     *
     * Bigger picture:
     * Lets the folder tests vary only the folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId the folder, or null for the root
     * @return the request
     */
    private DocumentCreateRequest createRequestInFolder(UUID folderId) {
        return new DocumentCreateRequest(DocumentEntityType.RELATION, relationId, legalEntityId, "Proposal",
                DocumentType.PROPOSAL, DocumentLanguage.EN, null, folderId);
    }

    /**
     * Purpose:
     * Groups the tests of creating a document.
     *
     * Bigger picture:
     * A create checks the owner, the legal entity, the folder and the template before it touches Blob
     * Storage.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    class Create {

        @Test
        void readyTemplate_copiesItsFilesToNewBlobsAndSetsBothAuthors() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            DocumentTemplate template = DocumentTemplate.builder()
                    .id(templateId)
                    .htmlBlobUrl("https://blob/template.html")
                    .pdfBlobUrl("https://blob/template.pdf")
                    .build();
            when(documentTemplateQueryService.getEntity(organizationId, templateId)).thenReturn(template);
            when(documentFileStorage.copy("https://blob/template.html", "https://blob/template.pdf"))
                    .thenReturn(new StoredDocumentFilesInternal("https://blob/copy.html", "https://blob/copy.pdf"));
            savesWhatItIsGiven();

            // Act
            service.create(organizationId, user, createRequest(templateId));

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            Document saved = captor.getValue();
            assertThat(saved.getHtmlBlobUrl()).isEqualTo("https://blob/copy.html");
            assertThat(saved.getPdfBlobUrl()).isEqualTo("https://blob/copy.pdf");
            assertThat(saved.getTemplateId()).isEqualTo(templateId);
            assertThat(saved.getTitle()).isEqualTo("Proposal");
            assertThat(saved.getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getCreatedById()).isEqualTo(user.getId());
            assertThat(saved.getUpdatedById()).isEqualTo(user.getId());
            verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId, ResourceAccessType.RELATION,
                    relationId, ResourceAccessAction.WRITE);
        }

        @Test
        void templateWithoutFiles_createsADocumentWithoutFiles() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateQueryService.getEntity(organizationId, templateId))
                    .thenReturn(DocumentTemplate.builder().id(templateId).build());
            savesWhatItIsGiven();

            // Act
            service.create(organizationId, user, createRequest(templateId));

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getHtmlBlobUrl()).isNull();
            assertThat(captor.getValue().getPdfBlobUrl()).isNull();
            verifyNoInteractions(documentFileStorage);
        }

        @Test
        void templateOfTheSameLegalEntity_copiesItsFiles() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateQueryService.getEntity(organizationId, templateId)).thenReturn(DocumentTemplate
                    .builder().id(templateId).legalEntityId(legalEntityId)
                    .htmlBlobUrl("https://blob/t.html").pdfBlobUrl("https://blob/t.pdf").build());
            when(documentFileStorage.copy("https://blob/t.html", "https://blob/t.pdf"))
                    .thenReturn(new StoredDocumentFilesInternal("https://blob/copy.html", "https://blob/copy.pdf"));
            savesWhatItIsGiven();

            // Act
            service.create(organizationId, user, createRequest(templateId));

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getPdfBlobUrl()).isEqualTo("https://blob/copy.pdf");
        }

        @Test
        void templateOfAnotherLegalEntity_throwsValidationBeforeAnyBlobOrRow() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateQueryService.getEntity(organizationId, templateId)).thenReturn(DocumentTemplate
                    .builder().id(templateId).legalEntityId(UUID.randomUUID())
                    .htmlBlobUrl("https://blob/t.html").pdfBlobUrl("https://blob/t.pdf").build());

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user, createRequest(templateId)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_USABLE.getCode());
            verifyNoInteractions(documentFileStorage);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        @Test
        void legalEntityOfAnotherOrganization_throwsNotFoundBeforeAnyBlobOrRow() {
            // Arrange
            when(legalEntityQueryService.getEntity(organizationId, legalEntityId))
                    .thenThrow(new NotFoundException(ExceptionDomainLegalEntityError.NOT_LEGAL_ENTITY_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user, createRequest(UUID.randomUUID())))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainLegalEntityError.NOT_LEGAL_ENTITY_FOUND.getCode());
            verifyNoInteractions(documentFileStorage);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        @Test
        void callerWithoutWriteOnTheRelation_isRefusedBeforeAnyLookup() {
            // Arrange
            doThrow(new ForbiddenException()).when(resourceAccessQueryService).verifyResourceAccess(user,
                    organizationId, ResourceAccessType.RELATION, relationId, ResourceAccessAction.WRITE);

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user, createRequest(null)))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(legalEntityQueryService, documentFileStorage);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        @Test
        void failedSave_deletesTheCopiedBlobsAndRethrows() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateQueryService.getEntity(organizationId, templateId)).thenReturn(DocumentTemplate
                    .builder().id(templateId).htmlBlobUrl("https://blob/t.html").pdfBlobUrl("https://blob/t.pdf").build());
            when(documentFileStorage.copy(anyString(), anyString()))
                    .thenReturn(new StoredDocumentFilesInternal("https://blob/copy.html", "https://blob/copy.pdf"));
            when(documentRepository.saveAndFlush(any(Document.class)))
                    .thenThrow(new DataIntegrityViolationException("boom"));

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user, createRequest(templateId)))
                    .isInstanceOf(DataIntegrityViolationException.class);
            verify(documentFileStorage).deleteQuietly("https://blob/copy.html", "https://blob/copy.pdf");
        }

        /**
         * Purpose:
         * Proves that a document created with a folder stores the folder after checking it belongs to the
         * organization.
         *
         * Bigger picture:
         * A document must never be filed in a folder of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withFolder_storesTheFolderAfterCheckingItBelongsToTheOrganization() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenReturn(DocumentFolder.builder().id(folderId).build());
            savesWhatItIsGiven();

            // Act
            service.create(organizationId, user, createRequestInFolder(folderId));

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getFolderId()).isEqualTo(folderId);
            verify(documentFolderQueryService).getEntity(organizationId, folderId);
        }

        /**
         * Purpose:
         * Proves that a document created without a folder is stored at the root without a folder lookup.
         *
         * Bigger picture:
         * The root of the library needs no folder, so no query is spent on it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withoutFolder_storesTheDocumentAtTheRootWithoutAFolderLookup() {
            // Arrange
            savesWhatItIsGiven();

            // Act
            service.create(organizationId, user, createRequestInFolder(null));

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getFolderId()).isNull();
            verifyNoInteractions(documentFolderQueryService);
        }

        /**
         * Purpose:
         * Proves that a folder of another organization answers DOC_NOT_003 before any blob or row is written.
         *
         * Bigger picture:
         * A refused create must leave Blob Storage and the database untouched.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void folderOfAnotherOrganization_throwsNotFoundBeforeAnyBlobOrRow() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user, createRequestInFolder(folderId)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND.getCode());
            verifyNoInteractions(documentFileStorage, documentTemplateQueryService);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Proves that a caller without WRITE on the owner is refused before the folder is read.
         *
         * Bigger picture:
         * A refused caller must not learn which folder ids exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void callerWithoutWriteOnTheOwner_isRefusedBeforeTheFolderIsRead() {
            // Arrange
            doThrow(new ForbiddenException()).when(resourceAccessQueryService).verifyResourceAccess(user,
                    organizationId, ResourceAccessType.RELATION, relationId, ResourceAccessAction.WRITE);

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user, createRequestInFolder(UUID.randomUUID())))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderQueryService);
        }
    }

    @Nested
    class Update {

        /**
         * Purpose:
         * Proves that the fields of a FILE document are refused with DOC_VAL_007 after the access check.
         *
         * Bigger picture:
         * A FILE document has no title, type, language or legal entity of its own to edit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Editing the fields of a FILE document is refused and changes nothing")
        void fileDocument_throwsValidationAfterTheAccessCheckAndSavesNothing() {
            // Arrange
            storedFile();
            DocumentUpdateRequest request = new DocumentUpdateRequest("NDA", DocumentType.NDA, DocumentLanguage.NL,
                    legalEntityId);

            // Act and assert
            assertThatThrownBy(() -> service.update(organizationId, user, documentId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_ACTION_NOT_ALLOWED_FOR_KIND.getCode());
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.DRIVE.getMinimumRole(), App.DRIVE);
            verify(documentRepository, never()).saveAndFlush(any());
            verifyNoInteractions(legalEntityQueryService);
        }

        @Test
        void request_replacesFieldsAndSetsTheLastEditor() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");
            UUID otherLegalEntityId = UUID.randomUUID();
            savesWhatItIsGiven();
            DocumentUpdateRequest request = new DocumentUpdateRequest(" NDA ", DocumentType.NDA, DocumentLanguage.NL,
                    otherLegalEntityId);

            // Act
            service.update(organizationId, user, documentId, request);

            // Assert
            assertThat(document.getTitle()).isEqualTo("NDA");
            assertThat(document.getType()).isEqualTo(DocumentType.NDA);
            assertThat(document.getLanguage()).isEqualTo(DocumentLanguage.NL);
            assertThat(document.getLegalEntityId()).isEqualTo(otherLegalEntityId);
            assertThat(document.getUpdatedById()).isEqualTo(user.getId());
            assertThat(document.getHtmlBlobUrl()).isEqualTo("https://blob/a.html");
            verify(legalEntityQueryService).getEntity(organizationId, otherLegalEntityId);
        }

        @Test
        void documentOfAnotherOrganization_throwsNotFound() {
            // Arrange
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId)).thenReturn(Optional.empty());
            DocumentUpdateRequest request = new DocumentUpdateRequest("NDA", DocumentType.NDA, DocumentLanguage.NL,
                    legalEntityId);

            // Act and assert
            assertThatThrownBy(() -> service.update(organizationId, user, documentId, request))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOUND.getCode());
            verifyNoInteractions(resourceAccessQueryService);
        }
    }

    /**
     * Purpose:
     * Groups the tests of filing a document in a folder.
     *
     * Bigger picture:
     * Filing changes the document, so it follows the checks of an update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    class AssignFolder {

        /**
         * Purpose:
         * Proves that a FILE document is filed with the organization check instead of an owner check.
         *
         * Bigger picture:
         * Imported files are sorted into folders like any other document.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A FILE document is filed in a folder after the organization's write check")
        void fileDocument_isFiledAfterTheOrganizationCheck() {
            // Arrange
            Document document = storedFile();
            UUID folderId = UUID.randomUUID();
            savesWhatItIsGiven();

            // Act
            service.assignFolder(organizationId, user, documentId, new DocumentFolderAssignRequest(folderId));

            // Assert
            assertThat(document.getFolderId()).isEqualTo(folderId);
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.DRIVE.getMinimumRole(), App.DRIVE);
            verify(documentFolderQueryService).getEntity(organizationId, folderId);
            verifyNoInteractions(resourceAccessQueryService);
        }

        /**
         * Purpose:
         * Proves that a folder of the organization files the document and records the caller as last editor.
         *
         * Bigger picture:
         * The library shows who moved a document last.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void folderOfTheOrganization_filesTheDocumentAndRecordsTheCallerAsLastEditor() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenReturn(DocumentFolder.builder().id(folderId).build());
            savesWhatItIsGiven();

            // Act
            service.assignFolder(organizationId, user, documentId, new DocumentFolderAssignRequest(folderId));

            // Assert
            assertThat(document.getFolderId()).isEqualTo(folderId);
            assertThat(document.getUpdatedById()).isEqualTo(user.getId());
            verify(documentRepository).saveAndFlush(document);
            verify(documentMapperHelper).toDetailResponse(organizationId, document);
        }

        /**
         * Purpose:
         * Proves that WRITE on the owner is checked before the folder is read.
         *
         * Bigger picture:
         * A refused caller must not learn which folder ids exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void checksWriteOnTheOwnerBeforeReadingTheFolder() {
            // Arrange
            stored("https://blob/a.html", "https://blob/a.pdf");
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenReturn(DocumentFolder.builder().id(folderId).build());
            savesWhatItIsGiven();

            // Act
            service.assignFolder(organizationId, user, documentId, new DocumentFolderAssignRequest(folderId));

            // Assert
            InOrder order = inOrder(resourceAccessQueryService, documentFolderQueryService);
            order.verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId,
                    ResourceAccessType.RELATION, relationId, ResourceAccessAction.WRITE);
            order.verify(documentFolderQueryService).getEntity(organizationId, folderId);
        }

        /**
         * Purpose:
         * Proves that no folder files the document at the root without a folder lookup.
         *
         * Bigger picture:
         * The root of the library needs no folder, so no query is spent on it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withoutFolder_filesTheDocumentAtTheRootWithoutAFolderLookup() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");
            document.setFolderId(UUID.randomUUID());
            savesWhatItIsGiven();

            // Act
            service.assignFolder(organizationId, user, documentId, new DocumentFolderAssignRequest(null));

            // Assert
            assertThat(document.getFolderId()).isNull();
            assertThat(document.getUpdatedById()).isEqualTo(user.getId());
            verifyNoInteractions(documentFolderQueryService);
        }

        /**
         * Purpose:
         * Proves that filing a document in its own folder again still saves it.
         *
         * Bigger picture:
         * A repeated request gets the same answer as the first one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void sameFolderAgain_stillSavesTheDocument() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");
            UUID folderId = UUID.randomUUID();
            document.setFolderId(folderId);
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenReturn(DocumentFolder.builder().id(folderId).build());
            savesWhatItIsGiven();

            // Act
            service.assignFolder(organizationId, user, documentId, new DocumentFolderAssignRequest(folderId));

            // Assert
            assertThat(document.getFolderId()).isEqualTo(folderId);
            verify(documentRepository).saveAndFlush(document);
        }

        /**
         * Purpose:
         * Proves that a document of another organization answers DOC_NOT_002 and reads nothing else.
         *
         * Bigger picture:
         * A foreign document id must look the same as a missing one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void documentOfAnotherOrganization_throwsNotFoundAndReadsNothingElse() {
            // Arrange
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId)).thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> service.assignFolder(organizationId, user, documentId,
                    new DocumentFolderAssignRequest(UUID.randomUUID())))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOUND.getCode());
            verifyNoInteractions(resourceAccessQueryService, documentFolderQueryService);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Proves that a caller without WRITE on the owner is refused and the document stays where it is.
         *
         * Bigger picture:
         * Only those who may change a document may move it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void callerWithoutWriteOnTheOwner_isRefusedAndTheDocumentStaysWhereItIs() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");
            UUID oldFolderId = UUID.randomUUID();
            document.setFolderId(oldFolderId);
            doThrow(new ForbiddenException()).when(resourceAccessQueryService).verifyResourceAccess(user,
                    organizationId, ResourceAccessType.RELATION, relationId, ResourceAccessAction.WRITE);

            // Act and assert
            assertThatThrownBy(() -> service.assignFolder(organizationId, user, documentId,
                    new DocumentFolderAssignRequest(UUID.randomUUID())))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(document.getFolderId()).isEqualTo(oldFolderId);
            verifyNoInteractions(documentFolderQueryService);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Proves that a folder of another organization answers DOC_NOT_003 and the document stays where it
         * is.
         *
         * Bigger picture:
         * A document must never be filed in the library of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void folderOfAnotherOrganization_throwsNotFoundAndTheDocumentStaysWhereItIs() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.assignFolder(organizationId, user, documentId,
                    new DocumentFolderAssignRequest(folderId)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND.getCode());
            assertThat(document.getFolderId()).isNull();
            verify(documentRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class ReplaceFiles {

        /**
         * Purpose:
         * Proves that replacing the HTML and PDF of a FILE document is refused before any blob is stored.
         *
         * Bigger picture:
         * A FILE document holds one stored file, not an HTML and a PDF.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Replacing the files of a FILE document is refused and stores no blob")
        void fileDocument_throwsValidationAndStoresNoBlob() {
            // Arrange
            storedFile();

            // Act and assert
            assertThatThrownBy(() -> service.replaceFiles(organizationId, user, documentId, html, pdf))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_ACTION_NOT_ALLOWED_FOR_KIND.getCode());
            verifyNoInteractions(documentFileStorage);
            verify(documentRepository, never()).saveAndFlush(any());
        }

        @Test
        void newFiles_areSavedThenTheOldBlobsRemovedAndTheLastEditorSet() {
            // Arrange
            Document document = stored("https://blob/old.html", "https://blob/old.pdf");
            when(documentFileStorage.store(html, pdf))
                    .thenReturn(new StoredDocumentFilesInternal("https://blob/new.html", "https://blob/new.pdf"));
            savesWhatItIsGiven();

            // Act
            service.replaceFiles(organizationId, user, documentId, html, pdf);

            // Assert
            assertThat(document.getHtmlBlobUrl()).isEqualTo("https://blob/new.html");
            assertThat(document.getPdfBlobUrl()).isEqualTo("https://blob/new.pdf");
            assertThat(document.getUpdatedById()).isEqualTo(user.getId());
            InOrder order = inOrder(resourceAccessQueryService, documentFileStorage, documentRepository);
            order.verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId,
                    ResourceAccessType.RELATION, relationId, ResourceAccessAction.WRITE);
            order.verify(documentFileStorage).store(html, pdf);
            order.verify(documentRepository).saveAndFlush(document);
            order.verify(documentFileStorage).deleteQuietly("https://blob/old.html", "https://blob/old.pdf");
        }

        @Test
        void callerWithoutWrite_storesNoBlob() {
            // Arrange
            stored(null, null);
            doThrow(new ForbiddenException()).when(resourceAccessQueryService).verifyResourceAccess(user,
                    organizationId, ResourceAccessType.RELATION, relationId, ResourceAccessAction.WRITE);

            // Act and assert
            assertThatThrownBy(() -> service.replaceFiles(organizationId, user, documentId, html, pdf))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFileStorage);
        }
    }

    @Nested
    class Delete {

        /**
         * Purpose:
         * Proves that a FILE document is deleted after the organization check, and its stored file after the row.
         *
         * Bigger picture:
         * A failed row delete must keep the file; a deleted row must not leave its file behind.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Deleting a FILE document removes the row first, then its stored file")
        void fileDocument_isDeletedAndFlushedBeforeItsStoredFile() {
            // Arrange
            Document document = storedFile();

            // Act
            service.delete(organizationId, user, documentId);

            // Assert
            InOrder order = inOrder(organizationAccessService, documentRepository, documentFileStorage);
            order.verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.DRIVE.getMinimumRole(), App.DRIVE);
            order.verify(documentRepository).delete(document);
            order.verify(documentRepository).flush();
            order.verify(documentFileStorage).deleteQuietly(null, null, "https://blob/f.docx");
            verifyNoInteractions(resourceAccessQueryService);
        }

        @Test
        void document_isDeletedAndFlushedBeforeItsBlobs() {
            // Arrange
            Document document = stored("https://blob/a.html", "https://blob/a.pdf");

            // Act
            service.delete(organizationId, user, documentId);

            // Assert
            InOrder order = inOrder(resourceAccessQueryService, documentRepository, documentFileStorage);
            order.verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId,
                    ResourceAccessType.RELATION, relationId, ResourceAccessAction.DELETE);
            order.verify(documentRepository).delete(document);
            order.verify(documentRepository).flush();
            order.verify(documentFileStorage).deleteQuietly("https://blob/a.html", "https://blob/a.pdf", null);
        }
    }

    @Nested
    class AttachTo {

        private final UUID mailId = UUID.randomUUID();

        /**
         * Purpose:
         * Proves that a FILE document is refused as a mail attachment before the mail is read.
         *
         * Bigger picture:
         * A snapshot is the PDF of a relation's document; a FILE document has neither.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Attaching a FILE document to a mail is refused before the mail is read")
        void fileDocument_throwsValidationBeforeTheMailIsRead() {
            // Arrange
            storedFile();

            // Act and assert
            assertThatThrownBy(() -> service.attachTo(user, organizationId, documentId, StorageEntityType.MAIL,
                    mailId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_ACTION_NOT_ALLOWED_FOR_KIND.getCode());
            verifyNoInteractions(mailQueryService, attachmentService, documentFileStorage);
        }

        @Test
        void mailOfTheSameRelation_storesTheCurrentPdfAsASnapshotWithTheDocumentId() {
            // Arrange
            stored("https://blob/a.html", "https://blob/a.pdf");
            when(mailQueryService.getEntity(organizationId, mailId))
                    .thenReturn(Mail.builder().id(mailId).relationId(relationId).build());
            byte[] bytes = "%PDF-1.7".getBytes();
            when(documentFileStorage.readPdf("https://blob/a.pdf")).thenReturn(bytes);
            AttachmentResponse stored = new AttachmentResponse(UUID.randomUUID(), "signed", "Proposal Fabrikam.pdf",
                    "application/pdf", 8L, StorageEntityType.MAIL, mailId, Instant.now(), null, null, documentId);
            when(attachmentService.storeDocumentSnapshot(eq(user), eq(organizationId), eq(StorageEntityType.MAIL),
                    eq(mailId), any(AttachmentContent.class), eq(documentId))).thenReturn(stored);

            // Act
            AttachmentResponse response = service.attachTo(user, organizationId, documentId, StorageEntityType.MAIL,
                    mailId);

            // Assert
            assertThat(response).isSameAs(stored);
            ArgumentCaptor<AttachmentContent> captor = ArgumentCaptor.forClass(AttachmentContent.class);
            verify(attachmentService).storeDocumentSnapshot(eq(user), eq(organizationId), eq(StorageEntityType.MAIL),
                    eq(mailId), captor.capture(), eq(documentId));
            assertThat(captor.getValue().fileName()).isEqualTo("Proposal Fabrikam.pdf");
            assertThat(captor.getValue().contentType()).isEqualTo("application/pdf");
            assertThat(captor.getValue().content()).isSameAs(bytes);
            verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId, ResourceAccessType.RELATION,
                    relationId, ResourceAccessAction.READ);
            verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId, ResourceAccessType.MAIL,
                    mailId, ResourceAccessAction.READ);
        }

        @Test
        void parentOtherThanAMail_throwsValidationBeforeAnyLookup() {
            // Act and assert
            assertThatThrownBy(() -> service.attachTo(user, organizationId, documentId, StorageEntityType.RELATION,
                    relationId))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(documentRepository, attachmentService);
        }

        @Test
        void documentWithoutPdf_throwsValidationWithoutPdf() {
            // Arrange
            stored(null, null);

            // Act and assert
            assertThatThrownBy(() -> service.attachTo(user, organizationId, documentId, StorageEntityType.MAIL, mailId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_WITHOUT_PDF.getCode());
            verifyNoInteractions(mailQueryService, attachmentService);
        }

        @Test
        void mailOfAnotherRelation_throwsValidationOtherRelation() {
            // Arrange
            stored("https://blob/a.html", "https://blob/a.pdf");
            when(mailQueryService.getEntity(organizationId, mailId))
                    .thenReturn(Mail.builder().id(mailId).relationId(UUID.randomUUID()).build());

            // Act and assert
            assertThatThrownBy(() -> service.attachTo(user, organizationId, documentId, StorageEntityType.MAIL, mailId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_OTHER_RELATION.getCode());
            verifyNoInteractions(attachmentService);
            verify(documentFileStorage, never()).readPdf(any());
        }

        @Test
        void mailOfAnotherOrganization_isRefusedByTheAccessCheckBeforeTheMailLookup() {
            // Arrange
            stored("https://blob/a.html", "https://blob/a.pdf");
            // Lenient, because the same method first checks the document's owner with other arguments.
            lenient().doThrow(new ForbiddenException()).when(resourceAccessQueryService).verifyResourceAccess(user,
                    organizationId, ResourceAccessType.MAIL, mailId, ResourceAccessAction.READ);

            // Act and assert
            assertThatThrownBy(() -> service.attachTo(user, organizationId, documentId, StorageEntityType.MAIL, mailId))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(mailQueryService, attachmentService);
            verify(documentFileStorage, never()).readPdf(any());
        }
    }

    @Nested
    class DeleteDocumentsByEntity {

        @Test
        void documentsOfTheOwner_areDeletedThenTheirBlobs() {
            // Arrange
            Document first = Document.builder().id(UUID.randomUUID()).htmlBlobUrl("h1").pdfBlobUrl("p1").build();
            Document second = Document.builder().id(UUID.randomUUID()).build();
            when(documentRepository.findByEntityTypeAndEntityId(DocumentEntityType.RELATION, relationId))
                    .thenReturn(List.of(first, second));

            // Act
            service.deleteDocumentsByEntity(DocumentEntityType.RELATION, relationId);

            // Assert
            InOrder order = inOrder(documentRepository, documentFileStorage);
            order.verify(documentRepository).deleteAllInBatch(List.of(first, second));
            order.verify(documentFileStorage).deleteQuietly("h1", "p1");
            order.verify(documentFileStorage).deleteQuietly(null, null);
        }

        @Test
        void ownerWithoutDocuments_deletesNothing() {
            // Arrange
            when(documentRepository.findByEntityTypeAndEntityId(DocumentEntityType.RELATION, relationId))
                    .thenReturn(List.of());

            // Act
            service.deleteDocumentsByEntity(DocumentEntityType.RELATION, relationId);

            // Assert
            verify(documentRepository, never()).deleteAllInBatch(any());
            verifyNoInteractions(documentFileStorage);
        }
    }

    @Nested
    @DisplayName("verifyUploadAccess")
    class VerifyUploadAccess {

        @Test
        @DisplayName("Without Drive access it is refused before the folder is looked for")
        void withoutLibraryAccess_isRefusedBeforeTheFolder() {
            // Arrange: no Drive for this user.
            doThrow(new ForbiddenException()).when(organizationAccessService).verifyOrganizationAccess(organizationId,
                    user.getId(), App.DRIVE.getMinimumRole(), App.DRIVE);

            // Act and assert: nothing about the folder is said.
            assertThatThrownBy(() -> service.verifyUploadAccess(organizationId, user, UUID.randomUUID()))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderQueryService);
        }

        @Test
        @DisplayName("A folder of another organization is not found")
        void folderOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no such folder.
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId)).thenThrow(new NotFoundException());

            // Act and assert: 404, and nothing is stored.
            assertThatThrownBy(() -> service.verifyUploadAccess(organizationId, user, folderId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(documentFileStorage);
        }
    }

    /**
     * Purpose:
     * Groups the tests of uploading a file as a FILE document.
     *
     * Bigger picture:
     * Access, the folder and the file are checked before the blob; a failed row write removes the blob.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    class Upload {

        private final MockMultipartFile file = new MockMultipartFile("file", "C:\\docs\\Offerte.docx",
                "text/html", new byte[] {1, 2, 3});

        /**
         * Purpose:
         * Makes the file storage clean names as in production and return a blob URL.
         *
         * Bigger picture:
         * The storage is a mock, so its name cleaning is stubbed with the result the real one gives.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        private void storesTheFile() {
            when(documentFileStorage.cleanFileName("C:\\docs\\Offerte.docx")).thenReturn("Offerte.docx");
            when(documentFileStorage.storeFile(file, "Offerte.docx")).thenReturn("https://blob/u.docx");
            when(documentFileStorage.resolveContentType("Offerte.docx")).thenReturn("application/octet-stream");
        }

        /**
         * Purpose:
         * Proves that an upload stores a FILE document with the file fields and the file name as title.
         *
         * Bigger picture:
         * The library import uploads without titles.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An upload stores a FILE document with the file fields and the file name as title")
        void withoutTitle_storesAFileDocumentNamedAfterTheFile() {
            // Arrange
            storesTheFile();
            savesWhatItIsGiven();
            when(documentMapperHelper.toDetailResponse(eq(organizationId), any(Document.class)))
                    .thenReturn(mock(DocumentDetailResponse.class));

            // Act
            service.upload(organizationId, user, null, "  ", file);

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            Document saved = captor.getValue();
            assertThat(saved.getKind()).isEqualTo(DocumentKind.FILE);
            assertThat(saved.getTitle()).isEqualTo("Offerte.docx");
            assertThat(saved.getFileName()).isEqualTo("Offerte.docx");
            assertThat(saved.getFileBlobUrl()).isEqualTo("https://blob/u.docx");
            assertThat(saved.getContentType()).isEqualTo("application/octet-stream");
            assertThat(saved.getFileSize()).isEqualTo(3L);
            assertThat(saved.getFolderId()).isNull();
            assertThat(saved.getEntityType()).isNull();
            assertThat(saved.getCreatedById()).isEqualTo(user.getId());
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.DRIVE.getMinimumRole(), App.DRIVE);
        }

        /**
         * Purpose:
         * Proves that a given title is trimmed and kept.
         *
         * Bigger picture:
         * A user may name an upload differently from its file.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A given title is trimmed and stored")
        void withTitle_storesTheTrimmedTitle() {
            // Arrange
            storesTheFile();
            savesWhatItIsGiven();
            when(documentMapperHelper.toDetailResponse(eq(organizationId), any(Document.class)))
                    .thenReturn(mock(DocumentDetailResponse.class));

            // Act
            service.upload(organizationId, user, null, "  Offer  ", file);

            // Assert
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getTitle()).isEqualTo("Offer");
        }

        /**
         * Purpose:
         * Proves that a caller without Drive access is refused before the folder and any blob.
         *
         * Bigger picture:
         * A refused request must leave nothing behind and reveal nothing about folders.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-24
         */
        @Test
        @DisplayName("Without Drive access the upload is refused before the folder and any blob")
        void withoutLibraryAccess_isRefusedBeforeTheFolderAndTheBlob() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            doThrow(new ForbiddenException()).when(organizationAccessService).verifyOrganizationAccess(organizationId,
                    user.getId(), App.DRIVE.getMinimumRole(), App.DRIVE);

            // Act and assert
            assertThatThrownBy(() -> service.upload(organizationId, user, folderId, null, file))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderQueryService, documentFileStorage, documentRepository);
        }

        /**
         * Purpose:
         * Proves that a folder of another organization answers 404 before any blob.
         *
         * Bigger picture:
         * A file never lands in another organization's library.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A folder of another organization answers DOC_NOT_003 before any blob")
        void folderOfAnotherOrganization_isRefusedBeforeTheBlob() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderQueryService.getEntity(organizationId, folderId)).thenThrow(
                    new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.upload(organizationId, user, folderId, null, file))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(documentFileStorage, documentRepository);
        }

        /**
         * Purpose:
         * Proves that a failed row write deletes the new blob and re-throws.
         *
         * Bigger picture:
         * No blob may remain that no row points at.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A failed row write deletes the new blob and fails the request")
        void rowWriteFails_deletesTheBlobAndRethrows() {
            // Arrange
            storesTheFile();
            DataIntegrityViolationException failure = new DataIntegrityViolationException("check");
            when(documentRepository.saveAndFlush(any(Document.class))).thenThrow(failure);

            // Act and assert
            assertThatThrownBy(() -> service.upload(organizationId, user, null, null, file)).isSameAs(failure);
            verify(documentFileStorage).deleteQuietly("https://blob/u.docx");
        }
    }

    @Nested
    @DisplayName("Save an edited file from the editor")
    class SaveEditedFile {

        private static final String EDITED_FILE_URL = "https://otak.example.test/office/cache/files/f/output.docx";
        private final UUID lastEditorId = UUID.randomUUID();

        private EuroOfficeCallback callback(int status, String key, List<String> users) {
            return new EuroOfficeCallback(key, status, EDITED_FILE_URL, users, "docx");
        }

        private void lastEditorIsMember() {
            when(organizationMemberQueryService.findMember(organizationId, lastEditorId))
                    .thenReturn(Optional.of(mock(OrganizationMember.class)));
        }

        private EuroOfficeEditedFile editedFileOf(int size) throws IOException {
            Path file = Files.createTempFile("document-service-", ".edited");
            Files.write(file, new byte[size]);
            return new EuroOfficeEditedFile(file, size);
        }

        @Test
        @DisplayName("A finished edit replaces the stored file, records the last editor and deletes the old blob")
        void finishedEdit_replacesTheFileAndDeletesTheOldBlob() throws IOException {
            // Arrange
            storedFile();
            lastEditorIsMember();
            EuroOfficeEditedFile editedFile = editedFileOf(2048);
            when(euroOfficeClient.downloadEditedFile(EDITED_FILE_URL)).thenReturn(editedFile);
            when(documentFileStorage.storeFile(any(InputStreamSource.class), eq(2048L), eq("Offerte Fabrikam.docx")))
                    .thenReturn("https://blob/n.docx");
            savesWhatItIsGiven();

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of(lastEditorId.toString(), UUID.randomUUID().toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.SAVED);
            ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
            verify(documentRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getFileBlobUrl()).isEqualTo("https://blob/n.docx");
            assertThat(captor.getValue().getFileSize()).isEqualTo(2048L);
            assertThat(captor.getValue().getUpdatedById()).isEqualTo(lastEditorId);
            assertThat(captor.getValue().getFileName()).isEqualTo("Offerte Fabrikam.docx");
            InOrder order = inOrder(documentRepository, documentFileStorage);
            order.verify(documentRepository).saveAndFlush(any(Document.class));
            order.verify(documentFileStorage).deleteQuietly("https://blob/f.docx");
            assertThat(Files.exists(editedFile.file())).isFalse();
        }

        @Test
        @DisplayName("A forced save stores the edited file like a finished edit")
        void forcedSave_replacesTheFile() throws IOException {
            // Arrange
            storedFile();
            lastEditorIsMember();
            when(euroOfficeClient.downloadEditedFile(EDITED_FILE_URL)).thenReturn(editedFileOf(10));
            when(documentFileStorage.storeFile(any(InputStreamSource.class), eq(10L), anyString()))
                    .thenReturn("https://blob/n.docx");
            savesWhatItIsGiven();

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(6, "f", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.SAVED);
            verify(documentFileStorage).deleteQuietly("https://blob/f.docx");
        }

        @Test
        @DisplayName("Statuses without a finished file are acknowledged without a lookup or a fetch")
        void statusWithoutFile_isAcknowledgedWithoutFetch() {
            // Arrange
            List<Integer> statuses = List.of(1, 3, 4, 7, 0, 5);

            // Act and assert
            for (Integer status : statuses) {
                DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                        callback(status, "f", List.of(lastEditorId.toString())));
                assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.ACKNOWLEDGED);
            }
            verifyNoInteractions(documentRepository, euroOfficeClient, documentFileStorage);
        }

        @Test
        @DisplayName("A key of an older version is refused with error 1, nothing is fetched or changed")
        void staleKey_failsWithoutFetch() {
            // Arrange
            storedFile();

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "older", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.FAILED);
            assertThat(outcome.getEditorError()).isEqualTo(1);
            verifyNoInteractions(euroOfficeClient, documentFileStorage);
            verify(documentRepository, never()).saveAndFlush(any(Document.class));
        }

        @Test
        @DisplayName("A last editor that is not a member id is refused with error 1, nothing is fetched")
        void lastEditorNotAMemberId_failsWithoutFetch() {
            // Arrange
            storedFile();

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of("uid-1")));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.FAILED);
            verifyNoInteractions(euroOfficeClient, documentFileStorage);
        }

        @Test
        @DisplayName("A document deleted during the session is acknowledged, as no retry can save the edits")
        void documentGone_isAcknowledged() {
            // Arrange
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId))
                    .thenReturn(Optional.empty());

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.ACKNOWLEDGED);
            verifyNoInteractions(euroOfficeClient, documentFileStorage);
        }

        @Test
        @DisplayName("A failed fetch keeps the stored file and answers error 1")
        void fetchFails_keepsTheFileAndFails() {
            // Arrange
            storedFile();
            lastEditorIsMember();
            when(euroOfficeClient.downloadEditedFile(EDITED_FILE_URL))
                    .thenThrow(new BadGatewayException(ExceptionDomainEuroOfficeError.UPS_EURO_OFFICE_FILE_UNAVAILABLE));

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.FAILED);
            verifyNoInteractions(documentFileStorage);
            verify(documentRepository, never()).saveAndFlush(any(Document.class));
        }

        @Test
        @DisplayName("A failed upload answers error 1 and leaves no temporary file")
        void uploadFails_failsAndDeletesTheTemporaryFile() throws IOException {
            // Arrange
            storedFile();
            lastEditorIsMember();
            EuroOfficeEditedFile editedFile = editedFileOf(10);
            when(euroOfficeClient.downloadEditedFile(EDITED_FILE_URL)).thenReturn(editedFile);
            when(documentFileStorage.storeFile(any(InputStreamSource.class), anyLong(), anyString()))
                    .thenThrow(new IllegalStateException("storage down"));

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.FAILED);
            assertThat(Files.exists(editedFile.file())).isFalse();
            verify(documentRepository, never()).saveAndFlush(any(Document.class));
        }

        @Test
        @DisplayName("A failed row write deletes the new blob, keeps the old one and answers error 1")
        void rowWriteFails_deletesTheNewBlobAndFails() throws IOException {
            // Arrange
            storedFile();
            lastEditorIsMember();
            when(euroOfficeClient.downloadEditedFile(EDITED_FILE_URL)).thenReturn(editedFileOf(10));
            when(documentFileStorage.storeFile(any(InputStreamSource.class), anyLong(), anyString()))
                    .thenReturn("https://blob/n.docx");
            when(documentRepository.saveAndFlush(any(Document.class)))
                    .thenThrow(new DataIntegrityViolationException("check"));

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.FAILED);
            verify(documentFileStorage).deleteQuietly("https://blob/n.docx");
            verify(documentFileStorage, never()).deleteQuietly("https://blob/f.docx");
        }

        @Test
        @DisplayName("A file saved while this one was fetched wins: the new blob is deleted and error 1 answered")
        void keyChangedDuringFetch_deletesTheNewBlobAndFails() throws IOException {
            // Arrange
            Document document = storedFile();
            lastEditorIsMember();
            when(euroOfficeClient.downloadEditedFile(EDITED_FILE_URL)).thenAnswer(invocation -> {
                document.setFileBlobUrl("https://blob/other.docx");
                return editedFileOf(10);
            });
            when(documentFileStorage.storeFile(any(InputStreamSource.class), anyLong(), anyString()))
                    .thenReturn("https://blob/n.docx");

            // Act
            DocumentEditorSaveOutcome outcome = service.saveEditedFile(organizationId, documentId,
                    callback(2, "f", List.of(lastEditorId.toString())));

            // Assert
            assertThat(outcome).isEqualTo(DocumentEditorSaveOutcome.FAILED);
            verify(documentFileStorage).deleteQuietly("https://blob/n.docx");
            verify(documentRepository, never()).saveAndFlush(any(Document.class));
        }
    }
}
