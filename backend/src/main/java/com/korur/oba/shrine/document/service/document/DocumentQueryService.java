package com.korur.oba.shrine.document.service.document;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.internal.DocumentEditorFileInternal;
import com.korur.oba.shrine.document.dto.request.document.DocumentQueryRequest;
import com.korur.oba.shrine.document.dto.response.document.DocumentDetailResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentEditorResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentListResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEditorMode;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read side of the document domain. Every method runs in a read-only transaction.
 *
 * @see DocumentService
 */
public interface DocumentQueryService {

    /**
     * Purpose:
     * Lists one page of the organization's documents, newest change first. Relations have no
     * per-user visibility, so access is checked once: READ on the given relation, or, without
     * one, the role and app that reading any relation needs.
     *
     * Bigger picture:
     * A folder filter must name a folder of the organization, so a foreign id answers 404 and never an empty page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-22
     * @updated 2026-12-11
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param request        paging and the optional filters
     * @return the page of list items
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException APP_SEC_001 without Aru access, or
     *         without Otak access to a relation filter
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException OTK_NOT_001 for a relation
     *         filter that does not exist
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException APP_SEC_002 for a relation filter
     *         of another organization
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 for a folder filter
     *         that the organization does not have
     */
    Page<DocumentListResponse> list(User user, UUID organizationId, DocumentQueryRequest request);

    /**
     * Reads one document with its snapshots, after READ on its owner; a FILE document has no owner
     * and needs the read role of the library, as the list does.
     *
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param documentId     the document
     * @return the detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_002
     */
    DocumentDetailResponse get(User user, UUID organizationId, UUID documentId);

    /**
     * Purpose:
     * Gives the signed editor config that opens a Word or Excel file of the library in the Euro
     * Office editor, for editing (WRITE on the library) or viewing (READ).
     *
     * Bigger picture:
     * The document is looked up within the organization and access is checked before anything
     * about the editor is told, so a caller without access learns nothing about its file.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param user           the caller, shown to co-editors
     * @param organizationId the organization from the checked request header
     * @param documentId     the document
     * @param mode           edit or view
     * @return the editor's public address and the signed config
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_002
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the access the mode needs
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DOC_STA_005 when the editor
     *         is not configured
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException DOC_VAL_008 for an HTML
     *         document, another format, no stored file, or a file over the editor's size limit
     */
    DocumentEditorResponse getEditor(User user, UUID organizationId, UUID documentId, DocumentEditorMode mode);

    /**
     * Purpose:
     * Reads the stored file of a document for the Euro Office editor server, which opens it.
     *
     * Bigger picture:
     * No user takes part: the editor server's token, verified by its security chain, names the
     * organization and document of the request path, so the lookup is by both ids and nothing comes
     * from a user session. Only a file that the editor may open is served, the same rule as for its
     * config, so a signed address never hands out an HTML document or a file over the size limit.
     * The document is checked in a short read-only transaction and the file is streamed after it, so no
     * database connection is held while the editor reads the file.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization from the signed request path
     * @param documentId     the document from the signed request path
     * @return the file's media type, stored size and open stream
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_002
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException DOC_VAL_008 for an HTML
     *         document, another format, no stored file, or a file over the editor's size limit
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.IntegrationErrorException AZR_UPS_002
     *         when the blob is missing or can not be read
     */
    DocumentEditorFileInternal readFileForEditor(UUID organizationId, UUID documentId);

    /**
     * Reads one document entity of the organization, without an access check, for other
     * services of the domain.
     *
     * @param organizationId the organization
     * @param documentId     the document
     * @return the entity
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_002
     */
    Document getEntity(UUID organizationId, UUID documentId);

    /**
     * Purpose:
     * Finds at most the given number of the organization's documents whose title contains the
     * search text, ignoring case, by title and then id, without an access check, for other domains.
     *
     * Bigger picture:
     * Lets a document be found by its title when a text mentions it. The search text is matched
     * literally, so a percent sign or an underscore finds only itself, and a null or blank search
     * matches every document of the organization. The caller checks access.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @param search         the text to find in the title; null or blank matches every document, and
     *                       text over the list search limit answers without a query
     * @param amount         the most documents to return; below 1 answers without a query
     * @return the matching documents, by title and then id; empty when nothing may be read
     */
    List<Document> searchEntities(UUID organizationId, String search, int amount);

    /**
     * Purpose:
     * Finds at most the given number of the organization's documents without an owner whose title
     * contains the search text, ignoring case, by title and then id, without an access check, for
     * other domains.
     *
     * Bigger picture:
     * The library is what Aru alone opens: a document owned by a relation also needs Otak. Leaving
     * owned documents out in the query, not after it, keeps the answer at the asked amount when a
     * caller without Otak searches. Search text, limit and order follow {@link #searchEntities}.
     * The caller checks access.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization
     * @param search         the text to find in the title; null or blank matches every document
     *                       without an owner, and text over the list search limit answers without a query
     * @param amount         the most documents to return; below 1 answers without a query
     * @return the matching documents without an owner, by title and then id
     */
    List<Document> searchLibraryEntities(UUID organizationId, String search, int amount);

    /**
     * Purpose:
     * Reads the documents of the organization among the given ids, without an access check, for
     * other domains.
     *
     * Bigger picture:
     * Lets a mention of a document resolve to the document it names: an id missing from the answer
     * is no document of the organization. Never throws for an unknown or foreign id. The caller
     * checks access.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @param documentIds    the document ids; empty answers without a query
     * @return the documents of the organization found, in no fixed order
     */
    List<Document> getEntitiesByIds(UUID organizationId, Collection<UUID> documentIds);

    /**
     * Tells whether a document of the organization names the legal entity.
     *
     * Called by {@link com.korur.oba.shrine.legalentity.service.impl.LegalEntityServiceImpl#delete},
     * which refuses to delete a legal entity in use.
     *
     * @param organizationId the organization
     * @param legalEntityId  the legal entity
     * @return true when at least one document names it
     */
    boolean existsByLegalEntity(UUID organizationId, UUID legalEntityId);

    /**
     * Purpose:
     * Tells whether a document of the organization is filed directly in the folder.
     *
     * Bigger picture:
     * Called by the folder service, which refuses to delete a folder that still holds documents
     * and reaches documents only through this service.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization
     * @param folderId       the folder
     * @return true when at least one document is filed in it
     */
    boolean existsInFolder(UUID organizationId, UUID folderId);
}
