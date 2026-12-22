package com.korur.oba.shrine.document.service.document.impl;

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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.dto.internal.DocumentEditorFileInternal;
import com.korur.oba.shrine.document.dto.request.document.DocumentQueryRequest;
import com.korur.oba.shrine.document.dto.response.document.DocumentEditorResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.enums.document.DocumentEditorMode;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.helper.common.DocumentFileStorage;
import com.korur.oba.shrine.document.helper.document.DocumentAccessHelper;
import com.korur.oba.shrine.document.helper.document.DocumentEditorConfigHelper;
import com.korur.oba.shrine.document.mapper.document.DocumentMapperHelper;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.repository.document.DocumentRepository;
import com.korur.oba.shrine.document.service.folder.DocumentFolderQueryService;
import com.korur.oba.shrine.document.validator.document.DocumentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Purpose:
 * Proves the reads of documents: access is checked once per page before any lookup, a folder
 * filter must name a folder of the organization, and a folder in use is told apart from an empty one.
 *
 * Bigger picture:
 * The query service is the only read path of documents, so tenant isolation of every filter is proven here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
class DocumentQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentMapperHelper documentMapperHelper;

    @Mock
    private ResourceAccessQueryService resourceAccessQueryService;

    @Mock
    private OrganizationAccessService organizationAccessService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    @Mock
    private DocumentFolderQueryService documentFolderQueryService;

    @Mock
    private DocumentEditorConfigHelper documentEditorConfigHelper;

    @Mock
    private DocumentFileStorage documentFileStorage;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final EuroOfficeProperties euroOfficeProperties = new EuroOfficeProperties();

    @Mock
    private Path<Object> ownerKind;

    private DocumentQueryServiceImpl service;
    private User user;

    /**
     * Purpose:
     * Builds the service on its mocks and a caller with an id.
     *
     * Bigger picture:
     * Every test starts from a fresh service and caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() {
        service = new DocumentQueryServiceImpl(documentRepository,
                new DocumentValidator(documentRepository, organizationMemberQueryService, loggingService), documentMapperHelper,
                resourceAccessQueryService, loggingService, new SortResolver(new LoggingService()),
                documentFolderQueryService,
                new DocumentAccessHelper(resourceAccessQueryService, organizationAccessService,
                        appAccessQueryService, loggingService),
                documentEditorConfigHelper, euroOfficeProperties, documentFileStorage, transactionManager);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    @SuppressWarnings("unchecked")
    private void listsAnEmptyPage() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<Document>(List.of(), invocation.getArgument(1), 0));
        when(documentMapperHelper.toListResponses(eq(organizationId), anyList())).thenReturn(List.of());
    }

    /**
     * Purpose:
     * Runs the query of the listed page against a criteria builder whose owner kind path is
     * {@link #ownerKind}, so a test can see which conditions the query holds.
     *
     * Bigger picture:
     * The narrowing must happen in the query, not on the loaded page, so the test inspects the
     * specification the repository received.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @return the criteria builder the query was built with
     */
    @SuppressWarnings("unchecked")
    private CriteriaBuilder buildListedQuery() {
        ArgumentCaptor<Specification<Document>> query = ArgumentCaptor.forClass(Specification.class);
        verify(documentRepository).findAll(query.capture(), any(Pageable.class));
        Root<Document> root = mock(Root.class);
        CriteriaBuilder criteriaBuilder = mock(CriteriaBuilder.class);
        lenient().when(root.get(DocumentConstant.FIELD_ENTITY_TYPE)).thenReturn(ownerKind);
        query.getValue().toPredicate(root, mock(CriteriaQuery.class), criteriaBuilder);
        return criteriaBuilder;
    }

    /**
     * Purpose:
     * Groups the tests of listing documents.
     *
     * Bigger picture:
     * The list is the library view, so its filters decide what a user sees.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    class ListDocuments {

        @Test
        void withRelationFilter_checksReadOnThatRelationOnly() {
            // Arrange
            UUID relationId = UUID.randomUUID();
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setRelationId(relationId);
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId, ResourceAccessType.RELATION,
                    relationId, ResourceAccessAction.READ);
            verifyNoInteractions(organizationAccessService);
        }

        @Test
        void withoutRelationFilter_checksAruAccessOnceAndSortsByLastChange() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            listsAnEmptyPage();

            // Act
            Page<?> page = service.list(user, organizationId, request);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.ARU.getMinimumRole(), App.ARU);
            verifyNoInteractions(resourceAccessQueryService);
            Sort.Order first = page.getPageable().getSort().getOrderFor("updatedAt");
            assertThat(first).isNotNull();
            assertThat(first.getDirection()).isEqualTo(Sort.Direction.DESC);
            assertThat(page.getPageable().getPageNumber()).isZero();
        }

        /**
         * Purpose:
         * Proves that a caller with Aru but without Otak gets only the documents without an owner.
         *
         * Bigger picture:
         * The detail of a relation document refuses that caller, so the list must not show its title,
         * relation or legal entity either; the query narrows, so the page and its total agree.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("Without Otak the unfiltered list holds only documents without an owner")
        void callerWithoutOtak_listsOnlyDocumentsWithoutAnOwner() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.OTAK)).thenReturn(false);
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            CriteriaBuilder criteriaBuilder = buildListedQuery();
            verify(criteriaBuilder).isNull(ownerKind);
        }

        /**
         * Purpose:
         * Proves that a caller with Otak gets every document of the organization.
         *
         * Bigger picture:
         * That caller opens relation documents one by one, so the list leaves none out.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("With Otak the unfiltered list holds relation documents too")
        void callerWithOtak_listsEveryDocument() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.OTAK)).thenReturn(true);
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            CriteriaBuilder criteriaBuilder = buildListedQuery();
            verify(criteriaBuilder, never()).isNull(any());
        }

        /**
         * Purpose:
         * Proves that a relation filter asks no app question beyond READ on the relation.
         *
         * Bigger picture:
         * READ on the relation already proved the caller opens its documents.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("A relation filter lists that relation's documents without narrowing")
        void withRelationFilter_doesNotNarrowToDocumentsWithoutAnOwner() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setRelationId(UUID.randomUUID());
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            verifyNoInteractions(appAccessQueryService);
            CriteriaBuilder criteriaBuilder = buildListedQuery();
            verify(criteriaBuilder, never()).isNull(any());
        }

        /**
         * Purpose:
         * Proves that a folder filter is checked against the organization after the access check.
         *
         * Bigger picture:
         * A caller without access must not learn which folder ids exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withFolderFilter_checksTheFolderBelongsToTheOrganizationAfterTheAccessCheck() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setFolderId(folderId);
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenReturn(DocumentFolder.builder().id(folderId).build());
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            InOrder order = inOrder(organizationAccessService, documentFolderQueryService, documentRepository);
            order.verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.ARU.getMinimumRole(), App.ARU);
            order.verify(documentFolderQueryService).getEntity(organizationId, folderId);
            order.verify(documentRepository).findAll(any(Specification.class), any(Pageable.class));
        }

        /**
         * Purpose:
         * Proves that a folder filter of another organization answers DOC_NOT_003 and reads no document.
         *
         * Bigger picture:
         * A foreign folder id must never return documents or an empty page.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withFolderOfAnotherOrganization_throwsNotFoundAndReadsNoDocument() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setFolderId(folderId);
            when(documentFolderQueryService.getEntity(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.list(user, organizationId, request))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND.getCode());
            verifyNoInteractions(documentRepository);
        }

        /**
         * Purpose:
         * Proves that a caller without Aru access is refused before any folder lookup.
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
        void callerWithoutAruAccess_isRefusedBeforeAnyFolderLookup() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setFolderId(folderId);
            doThrow(new ForbiddenException()).when(organizationAccessService).verifyOrganizationAccess(organizationId,
                    user.getId(), App.ARU.getMinimumRole(), App.ARU);

            // Act and assert
            assertThatThrownBy(() -> service.list(user, organizationId, request))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderQueryService, documentRepository);
        }

        /**
         * Purpose:
         * Proves that the rootOnly filter reads no folder.
         *
         * Bigger picture:
         * The root level needs no folder, so no query is spent on it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withRootOnly_readsNoFolder() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setRootOnly(true);
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            verifyNoInteractions(documentFolderQueryService);
            verify(documentRepository).findAll(any(Specification.class), any(Pageable.class));
        }

        /**
         * Purpose:
         * Proves that a list without a folder filter reads no folder.
         *
         * Bigger picture:
         * Clients that know nothing of folders pay nothing for them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void withoutFolderFilter_readsNoFolder() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            listsAnEmptyPage();

            // Act
            service.list(user, organizationId, request);

            // Assert
            verifyNoInteractions(documentFolderQueryService);
        }
    }

    /**
     * Purpose:
     * Groups the tests of telling whether a folder holds documents.
     *
     * Bigger picture:
     * The folder delete relies on this answer to refuse a folder that is not empty.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    class ExistsInFolder {

        /**
         * Purpose:
         * Proves that a document filed in the folder makes the answer true.
         *
         * Bigger picture:
         * A folder with documents must never be deleted.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void documentFiledInTheFolder_returnsTrue() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentRepository.existsByOrganizationIdAndFolderId(organizationId, folderId)).thenReturn(true);

            // Act
            boolean inUse = service.existsInFolder(organizationId, folderId);

            // Assert
            assertThat(inUse).isTrue();
        }

        /**
         * Purpose:
         * Proves that a folder without documents makes the answer false.
         *
         * Bigger picture:
         * An empty folder must be deletable.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void noDocumentInTheFolder_returnsFalse() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentRepository.existsByOrganizationIdAndFolderId(organizationId, folderId)).thenReturn(false);

            // Act
            boolean inUse = service.existsInFolder(organizationId, folderId);

            // Assert
            assertThat(inUse).isFalse();
        }

        /**
         * Purpose:
         * Proves that only the documents of the given organization are asked and no access is checked.
         *
         * Bigger picture:
         * The folder service has checked access already, and another organization never counts.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        void asksOnlyTheDocumentsOfTheGivenOrganization_andChecksNoAccess() {
            // Arrange
            UUID folderId = UUID.randomUUID();

            // Act
            service.existsInFolder(organizationId, folderId);

            // Assert
            verify(documentRepository).existsByOrganizationIdAndFolderId(organizationId, folderId);
            verifyNoInteractions(organizationAccessService, resourceAccessQueryService, documentFolderQueryService);
        }
    }

    @Nested
    class Get {

        /**
         * Purpose:
         * Proves that a FILE document is read after the organization's Aru check, without an owner check.
         *
         * Bigger picture:
         * A FILE document has no owner; the library's rule is the one the list applies.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A FILE document is read after the organization's Aru check")
        void fileDocument_checksTheOrganizationReadRoleAndAru() {
            // Arrange
            UUID documentId = UUID.randomUUID();
            Document document = Document.builder().id(documentId).organizationId(organizationId)
                    .kind(DocumentKind.FILE).build();
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId))
                    .thenReturn(Optional.of(document));

            // Act
            service.get(user, organizationId, documentId);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.ARU.getMinimumRole(), App.ARU);
            verify(documentMapperHelper).toDetailResponse(organizationId, document);
            verifyNoInteractions(resourceAccessQueryService);
        }

        @Test
        void documentOfTheOrganization_checksReadOnItsOwner() {
            // Arrange
            UUID documentId = UUID.randomUUID();
            UUID relationId = UUID.randomUUID();
            Document document = Document.builder().id(documentId).entityType(DocumentEntityType.RELATION)
                    .entityId(relationId).build();
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId))
                    .thenReturn(Optional.of(document));

            // Act
            service.get(user, organizationId, documentId);

            // Assert
            verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId, ResourceAccessType.RELATION,
                    relationId, ResourceAccessAction.READ);
            verify(documentMapperHelper).toDetailResponse(organizationId, document);
        }

        @Test
        void documentOfAnotherOrganization_throwsNotFound() {
            // Arrange
            UUID documentId = UUID.randomUUID();
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId)).thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> service.get(user, organizationId, documentId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOUND.getCode());
            verifyNoInteractions(resourceAccessQueryService, documentMapperHelper);
        }
    }

    /**
     * Purpose:
     * Sets the editor's addresses and a secret long enough for HS256, as in production.
     *
     * Bigger picture:
     * Most editor tests need a configured editor; the unconfigured case leaves this out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private void configureTheEditor() {
        euroOfficeProperties.setPublicUrl("https://otak.example.test/office");
        euroOfficeProperties.setInternalUrl("http://euro-office.test");
        euroOfficeProperties.setBackendUrl("http://oba-api.test");
        euroOfficeProperties.setJwtSecret("a-shared-secret-of-at-least-32-bytes");
    }

    /**
     * Purpose:
     * Stores a FILE document of the organization with the given file name and size.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private Document storedFileDocument(String fileName, long fileSize) {
        Document document = Document.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .kind(DocumentKind.FILE).fileName(fileName).fileSize(fileSize)
                .fileBlobUrl("https://blob.test/documents/" + UUID.randomUUID() + ".docx").build();
        when(documentRepository.findByIdAndOrganizationId(document.getId(), organizationId))
                .thenReturn(Optional.of(document));
        return document;
    }

    @Nested
    @DisplayName("Open a document in the editor")
    class GetEditor {

        @Test
        @DisplayName("Editing a Word file needs WRITE on the library and returns the signed config")
        void editWordFile_checksWriteAndReturnsTheConfig() {
            // Arrange
            configureTheEditor();
            Document document = storedFileDocument("Offer.docx", 1024L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("docx");
            DocumentEditorResponse expected = DocumentEditorResponse.builder().build();
            when(documentEditorConfigHelper.buildEditorResponse(organizationId, document, "docx", user,
                    DocumentEditorMode.EDIT)).thenReturn(expected);

            // Act
            DocumentEditorResponse response = service.getEditor(user, organizationId, document.getId(),
                    DocumentEditorMode.EDIT);

            // Assert
            assertThat(response).isSameAs(expected);
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.ARU.getMinimumRole(), App.ARU);
        }

        @Test
        @DisplayName("Viewing a file needs only READ on the library")
        void viewFile_checksRead() {
            // Arrange
            configureTheEditor();
            Document document = storedFileDocument("Budget.xlsx", 1024L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("xlsx");

            // Act
            service.getEditor(user, organizationId, document.getId(), DocumentEditorMode.VIEW);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    App.ARU.getMinimumRole(), App.ARU);
            verify(documentEditorConfigHelper).buildEditorResponse(organizationId, document, "xlsx", user,
                    DocumentEditorMode.VIEW);
        }

        @Test
        @DisplayName("A caller without access is refused before anything about the editor is told")
        void noAccess_throwsForbiddenBeforeTheEditorChecks() {
            // Arrange
            Document document = storedFileDocument("Offer.docx", 1024L);
            ForbiddenException refused = new ForbiddenException();
            doThrow(refused).when(organizationAccessService).verifyOrganizationAccess(organizationId,
                    user.getId(), App.ARU.getMinimumRole(), App.ARU);

            // Act and assert
            assertThatThrownBy(() -> service.getEditor(user, organizationId, document.getId(),
                    DocumentEditorMode.EDIT)).isSameAs(refused);
            verifyNoInteractions(documentEditorConfigHelper);
        }

        @Test
        @DisplayName("Without the editor's addresses or secret the editor is refused as not available")
        void editorNotConfigured_throwsConflict() {
            // Arrange
            Document document = storedFileDocument("Offer.docx", 1024L);

            // Act and assert
            assertThatThrownBy(() -> service.getEditor(user, organizationId, document.getId(),
                    DocumentEditorMode.EDIT))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.STA_DOCUMENT_EDITOR_NOT_CONFIGURED.getCode());
            verifyNoInteractions(documentEditorConfigHelper);
        }

        @Test
        @DisplayName("A file the editor does not take is refused and nothing is signed")
        void notEditableFile_throwsValidationAndSignsNothing() {
            // Arrange
            configureTheEditor();
            Document document = storedFileDocument("Contract.pdf", 1024L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("pdf");

            // Act and assert
            assertThatThrownBy(() -> service.getEditor(user, organizationId, document.getId(),
                    DocumentEditorMode.EDIT))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_EDITABLE.getCode());
            verify(documentEditorConfigHelper, never()).buildEditorResponse(any(), any(),
                    any(), any(), any());
        }

        @Test
        @DisplayName("A document of another organization answers as missing")
        void documentOfAnotherOrganization_throwsNotFound() {
            // Arrange
            UUID documentId = UUID.randomUUID();
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId)).thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> service.getEditor(user, organizationId, documentId, DocumentEditorMode.EDIT))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOUND.getCode());
            verifyNoInteractions(organizationAccessService, documentEditorConfigHelper);
        }
    }

    @Nested
    @DisplayName("Read a document file for the editor server")
    class ReadFileForEditor {

        @Test
        @DisplayName("The stored file of a Word document is streamed with its media type and stored size and no user access check")
        void wordFile_returnsTheStoredStreamWithItsMediaTypeAndSize() {
            // Arrange
            Document document = storedFileDocument("Offer.docx", 3L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("docx");
            InputStream stored = new ByteArrayInputStream(new byte[]{1, 2, 3});
            when(documentFileStorage.openFile(document.getFileBlobUrl())).thenReturn(stored);
            String wordType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            when(documentFileStorage.resolveContentType("Offer.docx")).thenReturn(wordType);

            // Act
            DocumentEditorFileInternal file = service.readFileForEditor(organizationId, document.getId());

            // Assert
            assertThat(file.content()).isSameAs(stored);
            assertThat(file.contentType()).isEqualTo(wordType);
            assertThat(file.contentLength()).isEqualTo(3L);
            verifyNoInteractions(organizationAccessService, resourceAccessQueryService);
        }

        @Test
        @DisplayName("The document is checked in a read-only transaction that ends before the file stream opens")
        void wordFile_opensTheStreamAfterTheReadOnlyTransactionEnded() {
            // Arrange
            Document document = storedFileDocument("Offer.docx", 3L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("docx");
            when(documentFileStorage.openFile(document.getFileBlobUrl()))
                    .thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
            ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);

            // Act
            service.readFileForEditor(organizationId, document.getId());

            // Assert
            InOrder order = inOrder(transactionManager, documentRepository, documentFileStorage);
            order.verify(transactionManager).getTransaction(definition.capture());
            order.verify(documentRepository).findByIdAndOrganizationId(document.getId(), organizationId);
            order.verify(transactionManager).commit(any());
            order.verify(documentFileStorage).openFile(document.getFileBlobUrl());
            assertThat(definition.getValue().isReadOnly()).isTrue();
        }

        @Test
        @DisplayName("A document of another organization answers as missing and no file is opened")
        void documentOfAnotherOrganization_throwsNotFoundAndOpensNothing() {
            // Arrange
            UUID documentId = UUID.randomUUID();
            when(documentRepository.findByIdAndOrganizationId(documentId, organizationId)).thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> service.readFileForEditor(organizationId, documentId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOUND.getCode());
            verifyNoInteractions(documentFileStorage);
        }

        @Test
        @DisplayName("A file the editor does not open is refused and not opened")
        void notEditableFile_throwsValidationAndOpensNothing() {
            // Arrange
            Document document = storedFileDocument("Contract.pdf", 1024L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("pdf");

            // Act and assert
            assertThatThrownBy(() -> service.readFileForEditor(organizationId, document.getId()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_EDITABLE.getCode());
            verifyNoInteractions(documentFileStorage);
        }

        @Test
        @DisplayName("A file over the editor's size limit is refused and not opened")
        void fileOverTheLimit_throwsValidationAndOpensNothing() {
            // Arrange
            euroOfficeProperties.setMaxFileBytes(1024L);
            Document document = storedFileDocument("Offer.docx", 1025L);
            when(documentEditorConfigHelper.findFileType(document)).thenReturn("docx");

            // Act and assert
            assertThatThrownBy(() -> service.readFileForEditor(organizationId, document.getId()))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(documentFileStorage);
        }
    }

    /**
     * Purpose:
     * Groups the tests of searching documents by title.
     *
     * Bigger picture:
     * The search serves mentions, so it must stay bounded and in a stable order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Search documents by title")
    class SearchEntities {

        @Test
        @DisplayName("Asking for no documents reads nothing")
        void amountZero_returnsEmptyWithoutQuery() {
            // Act
            List<Document> documents = service.searchEntities(organizationId, "contract", 0);

            // Assert
            assertThat(documents).isEmpty();
            verifyNoInteractions(documentRepository);
        }

        @Test
        @DisplayName("A search longer than the list search limit reads nothing")
        void searchOverMaxLength_returnsEmptyWithoutQuery() {
            // Arrange
            String tooLongSearch = "a".repeat(DocumentConstant.SEARCH_MAX_LENGTH + 1);

            // Act
            List<Document> documents = service.searchEntities(organizationId, tooLongSearch, 5);

            // Assert
            assertThat(documents).isEmpty();
            verifyNoInteractions(documentRepository);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("The search reads one page of the asked size, by title and then id")
        void positiveAmount_readsOnePageSortedByTitleThenId() {
            // Arrange
            Document document = Document.builder().title("Contract").build();
            when(documentRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<Document>(List.of(document)));
            ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

            // Act
            List<Document> documents = service.searchEntities(organizationId, "contract", 5);

            // Assert
            verify(documentRepository).findAll(any(Specification.class), pageableCaptor.capture());
            Sort byTitleThenId = Sort.by(Sort.Direction.ASC, "title").and(Sort.by(Sort.Direction.ASC, "id"));
            assertThat(pageableCaptor.getValue()).isEqualTo(PageRequest.of(0, 5, byTitleThenId));
            assertThat(documents).containsExactly(document);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("The search keeps documents with an owner in the query")
        void positiveAmount_doesNotNarrowToDocumentsWithoutAnOwner() {
            // Arrange
            when(documentRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<Document>(List.of()));

            // Act
            service.searchEntities(organizationId, "contract", 5);

            // Assert
            CriteriaBuilder criteriaBuilder = buildListedQuery();
            verify(criteriaBuilder, never()).isNull(any());
        }
    }

    /**
     * Purpose:
     * Groups the tests of searching the library, the documents without an owner, by title.
     *
     * Bigger picture:
     * A caller with Aru but without Otak finds mention targets through this search, so it must leave
     * relation documents out in the query and still follow the title search's limit and order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Search library documents by title")
    class SearchLibraryEntities {

        @Test
        @DisplayName("Asking for no documents reads nothing")
        void amountZero_returnsEmptyWithoutQuery() {
            // Act
            List<Document> documents = service.searchLibraryEntities(organizationId, "contract", 0);

            // Assert
            assertThat(documents).isEmpty();
            verifyNoInteractions(documentRepository);
        }

        @Test
        @DisplayName("A search longer than the list search limit reads nothing")
        void searchOverMaxLength_returnsEmptyWithoutQuery() {
            // Arrange
            String tooLongSearch = "a".repeat(DocumentConstant.SEARCH_MAX_LENGTH + 1);

            // Act
            List<Document> documents = service.searchLibraryEntities(organizationId, tooLongSearch, 5);

            // Assert
            assertThat(documents).isEmpty();
            verifyNoInteractions(documentRepository);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("The search reads one page of the asked size, by title and then id")
        void positiveAmount_readsOnePageSortedByTitleThenId() {
            // Arrange
            Document document = Document.builder().title("Handbook").build();
            when(documentRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<Document>(List.of(document)));
            ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

            // Act
            List<Document> documents = service.searchLibraryEntities(organizationId, "hand", 5);

            // Assert
            verify(documentRepository).findAll(any(Specification.class), pageableCaptor.capture());
            Sort byTitleThenId = Sort.by(Sort.Direction.ASC, "title").and(Sort.by(Sort.Direction.ASC, "id"));
            assertThat(pageableCaptor.getValue()).isEqualTo(PageRequest.of(0, 5, byTitleThenId));
            assertThat(documents).containsExactly(document);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("The search leaves documents with an owner out in the query")
        void positiveAmount_narrowsToDocumentsWithoutAnOwner() {
            // Arrange
            when(documentRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<Document>(List.of()));

            // Act
            service.searchLibraryEntities(organizationId, "hand", 5);

            // Assert
            CriteriaBuilder criteriaBuilder = buildListedQuery();
            verify(criteriaBuilder).isNull(ownerKind);
        }
    }

    /**
     * Purpose:
     * Groups the tests of reading documents by their ids.
     *
     * Bigger picture:
     * A mention resolves to its document through this read, without an access check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Read documents by ids")
    class GetEntitiesByIds {

        @Test
        @DisplayName("No ids read nothing")
        void emptyIds_returnsEmptyWithoutQuery() {
            // Act
            List<Document> documents = service.getEntitiesByIds(organizationId, List.of());

            // Assert
            assertThat(documents).isEmpty();
            verifyNoInteractions(documentRepository);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("The documents the organization holds among the ids are returned as read")
        void ids_returnsWhatTheRepositoryReturns() {
            // Arrange
            Document document = Document.builder().title("Offer").build();
            document.setId(UUID.randomUUID());
            when(documentRepository.findAll(any(Specification.class))).thenReturn(List.of(document));

            // Act
            List<Document> documents = service.getEntitiesByIds(organizationId,
                    List.of(document.getId(), UUID.randomUUID()));

            // Assert
            assertThat(documents).containsExactly(document);
        }
    }
}
