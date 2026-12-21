package com.korur.oba.shrine.document.specification.document;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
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

    /**
     * Purpose:
     * Matches the documents without an owner, which are the FILE documents of the library.
     *
     * Bigger picture:
     * Narrows the list of a caller who may open the library but not the owners of documents, so the
     * page holds only what that caller may open one by one, and its total counts only those rows.
     * The table check gives every HTML document an owner and no FILE document one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @return the condition that the document has no owner
     */
    public static Specification<Document> withoutOwner() {
        return (root, query, cb) -> cb.isNull(root.get(DocumentConstant.FIELD_ENTITY_TYPE));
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

    private static Specification<Document> searchSpecification(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        // Both sides are lower-cased, so the match ignores case on every database collation.
        String pattern = "%" + keyword.trim().toLowerCase() + "%";
        return (root, query, cb) -> cb.like(cb.lower(root.get(DocumentConstant.FIELD_TITLE)), pattern);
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
