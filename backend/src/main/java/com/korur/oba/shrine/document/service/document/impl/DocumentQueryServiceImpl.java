package com.korur.oba.shrine.document.service.document.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.shrine.document.constant.service.document.DocumentServiceLogConstant.*;

import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.dto.internal.DocumentEditorFileInternal;
import com.korur.oba.shrine.document.dto.request.document.DocumentQueryRequest;
import com.korur.oba.shrine.document.dto.response.document.DocumentDetailResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentEditorResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentListResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEditorMode;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.helper.common.DocumentFileStorage;
import com.korur.oba.shrine.document.helper.document.DocumentAccessHelper;
import com.korur.oba.shrine.document.helper.document.DocumentEditorConfigHelper;
import com.korur.oba.shrine.document.mapper.document.DocumentMapperHelper;
import com.korur.oba.shrine.document.repository.document.DocumentRepository;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.document.service.folder.DocumentFolderQueryService;
import com.korur.oba.shrine.document.specification.document.DocumentSpecification;
import com.korur.oba.shrine.document.validator.document.DocumentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements the reads of documents. The contract is on {@link DocumentQueryService}.
 *
 * Bigger picture:
 * Checks access once per request, then reads through specifications and the mapper helper; the
 * folder filter is checked through the folder query service, never the folder repository.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-22
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.document.service.document.DocumentService
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentQueryServiceImpl implements DocumentQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentQueryServiceImpl.class);

    private final DocumentRepository documentRepository;
    private final DocumentValidator documentValidator;
    private final DocumentMapperHelper documentMapperHelper;
    private final ResourceAccessQueryService resourceAccessQueryService;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;
    private final DocumentFolderQueryService documentFolderQueryService;
    private final DocumentAccessHelper documentAccessHelper;
    private final DocumentEditorConfigHelper documentEditorConfigHelper;
    private final EuroOfficeProperties euroOfficeProperties;
    private final DocumentFileStorage documentFileStorage;
    private final PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Lists one page of the organization's documents after the access and folder filter checks.
     *
     * Bigger picture:
     * Relations are the only owner kind and have no per-user visibility, so one check covers
     * the page: READ on the relation filter, which refuses a relation of another organization, or
     * else the library's rule, Aru in the organization. Without the relation filter, a caller who
     * may not read relations (Otak) gets only the documents without an owner, as the detail of a
     * relation document refuses that caller; the query narrows, so the page and its total agree.
     * A folder filter is checked after access, so a caller without access learns nothing about
     * folder ids.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-22
     * @updated 2026-12-21
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param request        paging and the optional filters
     * @return the page of list items
     */
    @Override
    public Page<DocumentListResponse> list(User user, UUID organizationId, DocumentQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_DOCUMENTS, organizationId, request);

        // READ on the relation filter, or else the library's rule
        verifyListAccess(user, organizationId, request);
        // A folder filter must name a folder of the organization, so a foreign id answers 404, not an empty page
        verifyFolderFilter(organizationId, request.getFolderId());
        // Relation documents are listed only to a caller who may open them one by one
        Specification<Document> visibleDocuments = buildVisibleDocuments(user, organizationId, request);

        Pageable pageable = sortResolver.toPageable(request);
        Page<Document> documents = documentRepository.findAll(visibleDocuments, pageable);
        // Mapped as a whole page, so names and counts are read once per page, not per row.
        return new PageImpl<>(documentMapperHelper.toListResponses(organizationId, documents.getContent()),
                pageable, documents.getTotalElements());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DocumentDetailResponse get(User user, UUID organizationId, UUID documentId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, READING_DOCUMENT, documentId, organizationId);

        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        documentAccessHelper.verifyAccess(user, organizationId, document, ResourceAccessAction.READ);
        return documentMapperHelper.toDetailResponse(organizationId, document);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DocumentEditorResponse getEditor(User user, UUID organizationId, UUID documentId,
                                            DocumentEditorMode mode) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, READING_EDITOR, documentId, organizationId, mode);

        // Only a document of the organization is opened; another tenant's answers as missing
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        // Editing writes the document, viewing reads it
        documentAccessHelper.verifyAccess(user, organizationId, document, mode.getRequiredAction());
        // Without the editor's addresses and secret no session can be signed
        documentValidator.ensureEditorConfigured(documentId, euroOfficeProperties);
        // Only a stored Word or Excel file within the editor's size limit opens
        String fileType = documentEditorConfigHelper.findFileType(document);
        documentValidator.ensureEditableInOffice(document, fileType, euroOfficeProperties.getMaxFileBytes());
        // The signed config for this caller and mode
        DocumentEditorResponse response = documentEditorConfigHelper.buildEditorResponse(organizationId, document,
                fileType, user, mode);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, EDITOR_READ, documentId, mode);
        return response;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DocumentEditorFileInternal readFileForEditor(UUID organizationId, UUID documentId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, READING_EDITOR_FILE, documentId, organizationId);

        // The document is found and checked in a short read-only transaction, so no database connection
        // is held while the editor reads the file
        TransactionTemplate readOnlyTransaction = buildReadOnlyTransaction();
        Document document = readOnlyTransaction.execute((TransactionStatus status) ->
                findEditableDocument(organizationId, documentId));
        // The media type of the file name the editor opens
        String contentType = documentFileStorage.resolveContentType(document.getFileName());
        // The stored file opens as a stream only after the transaction ended
        InputStream content = documentFileStorage.openFile(document.getFileBlobUrl());

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, EDITOR_FILE_READ, documentId, document.getFileSize());
        return new DocumentEditorFileInternal(contentType, document.getFileSize(), content);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Document getEntity(UUID organizationId, UUID documentId) {
        return documentValidator.ensureDocumentExists(organizationId, documentId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Document> searchEntities(UUID organizationId, String search, int amount) {
        // Record where documents are searched and how many are wanted, never what is typed
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, SEARCHING_DOCUMENTS, organizationId, amount);
        // Read the first page of the organization's documents whose title holds the text
        List<Document> matchingDocuments = findDocumentsMatchingTheSearch(search, amount, buildTitleSearch(organizationId, search));
        // Record how many documents matched
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DOCUMENTS_SEARCHED, organizationId, matchingDocuments.size());
        return matchingDocuments;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Document> searchLibraryEntities(UUID organizationId, String search, int amount) {
        // Record where library documents are searched and how many are wanted, never what is typed
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, SEARCHING_DOCUMENTS, organizationId, amount);
        // Read the first page of the documents without an owner whose title holds the text
        List<Document> matchingDocuments = findDocumentsMatchingTheSearch(search, amount,
                buildTitleSearch(organizationId, search).and(DocumentSpecification.withoutOwner()));
        // Record how many documents matched
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DOCUMENTS_SEARCHED, organizationId, matchingDocuments.size());
        return matchingDocuments;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Document> getEntitiesByIds(UUID organizationId, Collection<UUID> documentIds) {
        // Record for how many documents the caller asks
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, READING_DOCUMENTS_BY_IDS, organizationId, documentIds.size());
        // Read the documents of this organization among the ids
        List<Document> documentsOfTheOrganization = findDocumentsOfTheOrganization(organizationId, documentIds);
        // Record how many of them are documents of the organization
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DOCUMENTS_BY_IDS_READ, organizationId, documentsOfTheOrganization.size());
        return documentsOfTheOrganization;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean existsByLegalEntity(UUID organizationId, UUID legalEntityId) {
        return documentRepository.existsByOrganizationIdAndLegalEntityId(organizationId, legalEntityId);
    }

    /**
     * Purpose:
     * Tells whether a document of the organization is filed directly in the folder.
     *
     * Bigger picture:
     * One exists query, so the delete check of a folder never reads the documents themselves.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization
     * @param folderId       the folder
     * @return true when at least one document is filed in it
     */
    @Override
    public boolean existsInFolder(UUID organizationId, UUID folderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, CHECKING_FOLDER_IN_USE, folderId);

        // Whether at least one document of the organization is filed directly in the folder
        boolean inUse = documentRepository.existsByOrganizationIdAndFolderId(organizationId, folderId);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FOLDER_IN_USE_CHECKED, folderId, inUse);
        return inUse;
    }

    /**
     * Purpose:
     * Verifies that the caller may list the documents the request asks for.
     *
     * Bigger picture:
     * A relation filter asks for the documents of one relation, so the caller needs READ on it, which
     * also refuses a relation of another organization; without it the list is the library's, so the
     * caller needs the library's rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param request        the optional filters
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException when the caller lacks access
     */
    private void verifyListAccess(User user, UUID organizationId, DocumentQueryRequest request) {
        if (request.getRelationId() != null) {
            resourceAccessQueryService.verifyResourceAccess(user, organizationId,
                    DocumentEntityType.RELATION.getResourceAccessType(), request.getRelationId(),
                    ResourceAccessAction.READ);
        } else {
            documentAccessHelper.verifyLibraryAccess(user, organizationId, ResourceAccessAction.READ);
        }
    }

    /**
     * Purpose:
     * Builds the query of the documents the caller may see on the list.
     *
     * Bigger picture:
     * The detail of a relation document refuses a caller who may not read relations, so the list
     * leaves those documents out for that caller in the query itself: paging and the total then
     * count only what the caller sees. A relation filter has already proved READ on its relation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param request        the optional filters
     * @return the organization filter, the request's filters and, when needed, the ownerless condition
     */
    private Specification<Document> buildVisibleDocuments(User user, UUID organizationId,
                                                          DocumentQueryRequest request) {
        Specification<Document> requestedDocuments = DocumentSpecification.filterBy(organizationId, request);
        if (request.getRelationId() != null) {
            return requestedDocuments;
        }
        if (documentAccessHelper.isRelationDocumentReader(user, organizationId)) {
            return requestedDocuments;
        }
        return requestedDocuments.and(DocumentSpecification.withoutOwner());
    }

    /**
     * Purpose:
     * Checks that the folder filter, when given, is a folder of the organization.
     *
     * Bigger picture:
     * A foreign or missing folder answers 404 instead of an empty page that would hide the mistake.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param folderId       the folder filter, or null for none
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 for a
     *         missing folder or one of another organization
     */
    private void verifyFolderFilter(UUID organizationId, UUID folderId) {
        if (folderId == null) {
            return;
        }
        documentFolderQueryService.getEntity(organizationId, folderId);
    }

    /**
     * Builds a read-only transaction for the editor's file lookup, which runs outside the class's own
     * transaction so that the file stream does not keep a database connection.
     *
     * @return a read-only transaction template
     */
    private TransactionTemplate buildReadOnlyTransaction() {
        TransactionTemplate readOnlyTransaction = new TransactionTemplate(transactionManager);
        readOnlyTransaction.setReadOnly(true);
        return readOnlyTransaction;
    }

    /**
     * Finds the document of the signed request and checks that the editor may open its file.
     *
     * @param organizationId the organization from the signed request path
     * @param documentId     the document from the signed request path
     * @return the document whose stored file the editor may open
     */
    private Document findEditableDocument(UUID organizationId, UUID documentId) {
        // Only a document of the signed organization is served; another tenant's answers as missing
        Document document = documentValidator.ensureDocumentExists(organizationId, documentId);
        // Only a file the editor may open is served, as for its config
        String fileType = documentEditorConfigHelper.findFileType(document);
        documentValidator.ensureEditableInOffice(document, fileType, euroOfficeProperties.getMaxFileBytes());
        return document;
    }

    /**
     * Purpose:
     * Reads the first page of the documents the search condition matches, by title and then id.
     *
     * Bigger picture:
     * Feeds {@link #searchEntities} and {@link #searchLibraryEntities}; the library search narrows
     * the condition to documents without an owner, so the page is still full. An amount below 1
     * wants nothing, and a search longer than the list's limit could never pass the list's own
     * request check, so both answer without a query. Mention suggestions use a fixed alphabetical
     * order, not a user-chosen list order, so the order is set here and the list keeps its own fixed
     * default order. The id breaks ties between equal titles, so the same search always gives the
     * same page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param search          the text the condition looks for in the title, checked against the limit
     * @param amount          the most documents to return
     * @param searchCondition the organization, title and any narrowing every returned document meets
     * @return the matching documents, by title and then id; empty when nothing may be read
     */
    private List<Document> findDocumentsMatchingTheSearch(String search, int amount, Specification<Document> searchCondition) {
        // Asking for no documents reads nothing
        if (amount < 1) {
            return List.of();
        }
        // A search beyond the list's limit is refused as the list refuses it, without a query
        if (search != null && search.length() > DocumentConstant.SEARCH_MAX_LENGTH) {
            return List.of();
        }
        Sort byTitle = Sort.by(Sort.Direction.ASC, DocumentConstant.FIELD_TITLE)
                .and(Sort.by(Sort.Direction.ASC, DocumentConstant.FIELD_ID));
        return documentRepository.findAll(searchCondition, PageRequest.of(0, amount, byTitle)).getContent();
    }

    /**
     * Purpose:
     * Builds the condition for the organization's documents whose title contains the search text.
     *
     * Bigger picture:
     * Goes through the list's own filter, so the title is matched literally and ignoring case
     * exactly as the document list matches it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization
     * @param search         the text to find in the title; null or blank matches every document
     * @return the condition
     */
    private Specification<Document> buildTitleSearch(UUID organizationId, String search) {
        DocumentQueryRequest searchRequest = new DocumentQueryRequest();
        searchRequest.setSearch(search);
        return DocumentSpecification.filterBy(organizationId, searchRequest);
    }

    /**
     * Purpose:
     * Reads the documents of the organization among the ids.
     *
     * Bigger picture:
     * Feeds {@link #getEntitiesByIds}; no ids means no query, since nothing can match.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @param documentIds    the document ids
     * @return the documents of the organization found
     */
    private List<Document> findDocumentsOfTheOrganization(UUID organizationId, Collection<UUID> documentIds) {
        // No ids means no documents to read
        if (documentIds.isEmpty()) {
            return List.of();
        }
        return documentRepository.findAll(DocumentSpecification.hasIdIn(organizationId, documentIds));
    }
}
