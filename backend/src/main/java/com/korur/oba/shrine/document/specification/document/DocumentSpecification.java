package com.korur.oba.shrine.document.specification.document;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.dto.request.document.DocumentQueryRequest;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.enums.common.DocumentType;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;

/**
 * JPA specifications of the document list. {@link #filterBy} always holds the organization
 * filter, so a page never mixes tenants; every other filter is a no-op when its value is null.
 */
public final class DocumentSpecification {

    private DocumentSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    private static Specification<Document> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Joins the organization filter with every filter the request gives, folder filters included.
     *
     * Bigger picture:
     * The only way the document list builds its query, so tenant isolation holds for every filter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-22
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @return the documents of that organization
     */
    public static Specification<Document> belongsToOrganization(UUID organizationId) {
        return (root, query, cb) -> cb.equal(root.get(DocumentConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    private static Specification<Document> relationSpecification(UUID relationId) {
        if (relationId == null) {
            return noOp();
        }
        // The owner kind is part of the match, so a future owner kind with the same id never matches.
        return (root, query, cb) -> cb.and(
                cb.equal(root.get(DocumentConstant.FIELD_ENTITY_TYPE), DocumentEntityType.RELATION),
                cb.equal(root.get(DocumentConstant.FIELD_ENTITY_ID), relationId));
    }

    private static Specification<Document> legalEntitySpecification(UUID legalEntityId) {
        if (legalEntityId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(DocumentConstant.FIELD_LEGAL_ENTITY_ID), legalEntityId);
    }

    private static Specification<Document> languageSpecification(DocumentLanguage language) {
        if (language == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(DocumentConstant.FIELD_LANGUAGE), language);
    }

    private static Specification<Document> typeSpecification(DocumentType type) {
        if (type == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(DocumentConstant.FIELD_TYPE), type);
    }

    /**
     * Purpose:
     * Matches the documents filed directly in the folder, or every document without one.
     *
     * Bigger picture:
     * Documents in a subfolder belong to that subfolder's page, so the library shows one level.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId the folder filter, or null for none
     * @return the folder condition, or a no-op
     */
    private static Specification<Document> folderSpecification(UUID folderId) {
        if (folderId == null) {
            return noOp();
        }
        // Direct contents only: documents in a subfolder belong to that subfolder's page.
        return (root, query, cb) -> cb.equal(root.get(DocumentConstant.FIELD_FOLDER_ID), folderId);
    }

    /**
     * Purpose:
     * Matches the documents outside every folder when rootOnly is true, or every document.
     *
     * Bigger picture:
     * Gives the root level of the library its own page beside the folders.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param rootOnly true for the root level only; null or false for none
     * @return the root condition, or a no-op
     */
    private static Specification<Document> rootOnlySpecification(Boolean rootOnly) {
        if (!Boolean.TRUE.equals(rootOnly)) {
            return noOp();
        }
        return (root, query, cb) -> cb.isNull(root.get(DocumentConstant.FIELD_FOLDER_ID));
    }

    /**
     * Purpose:
     * Matches the title, case ignored. Returns no-op if keyword is null or blank.
     *
     * Bigger picture:
     * The wildcards of LIKE are escaped, so a search for "100%" matches only that text
     * and a user cannot widen the search by accident.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-22
     * @updated 2026-12-21
     * @param keyword the partial title
     * @return the search filter, or a no-op
     */
    private static Specification<Document> searchSpecification(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        // Both sides are lower-cased, so the match ignores case on every database collation.
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(DocumentConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        DocumentConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = DocumentConstant.LIKE_WILDCARD + escaped + DocumentConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.like(cb.lower(root.get(DocumentConstant.FIELD_TITLE)), pattern,
                DocumentConstant.LIKE_ESCAPE);
    }

    private static Specification<Document> idSpecification(Collection<UUID> documentIds) {
        // No ids means no document, never every document, and keeps an empty IN out of the SQL.
        if (documentIds == null || documentIds.isEmpty()) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> root.get(DocumentConstant.FIELD_ID).in(documentIds);
    }

    /**
     * Purpose:
     * Matches the documents of the organization whose title holds the search text.
     *
     * Bigger picture:
     * Lets another domain look documents up by title without a list request, while the
     * organization filter keeps every result inside the tenant. A null or blank search
     * matches every document of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param search         the partial title, or null for none
     * @return the organization filter and the title search, joined with and
     */
    public static Specification<Document> searchByTitle(UUID organizationId, String search) {
        return belongsToOrganization(organizationId).and(searchSpecification(search));
    }

    /**
     * Purpose:
     * Matches the documents of the organization with one of the given ids.
     *
     * Bigger picture:
     * An id of another organization's document never matches, so a lookup by id cannot
     * read across tenants. An empty collection matches no document.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param documentIds    the ids to look up
     * @return the organization filter and the id filter, joined with and
     */
    public static Specification<Document> hasIdIn(UUID organizationId, Collection<UUID> documentIds) {
        return belongsToOrganization(organizationId).and(idSpecification(documentIds));
    }

    /**
     * Purpose:
     * Joins the organization filter with every filter the request gives, folder filters included.
     *
     * Bigger picture:
     * The only way the document list builds its query, so tenant isolation holds for every filter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-22
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param request        the optional filters
     * @return the organization filter and every given filter, joined with and
     */
    public static Specification<Document> filterBy(UUID organizationId, DocumentQueryRequest request) {
        return belongsToOrganization(organizationId)
                .and(relationSpecification(request.getRelationId()))
                .and(legalEntitySpecification(request.getLegalEntityId()))
                .and(languageSpecification(request.getLanguage()))
                .and(typeSpecification(request.getType()))
                .and(folderSpecification(request.getFolderId()))
                .and(rootOnlySpecification(request.getRootOnly()))
                .and(searchSpecification(request.getSearch()));
    }
}
