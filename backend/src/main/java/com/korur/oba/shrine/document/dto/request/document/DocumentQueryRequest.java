package com.korur.oba.shrine.document.dto.request.document;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.annotation.NullOrNotBlank;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.enums.common.DocumentType;

/**
 * Purpose:
 * Query parameters of GET /documents: the one-based page and page size of
 * {@link QueryRequest} and optional filters. Every filter left out matches every document.
 *
 * Bigger picture:
 * Without folderId and rootOnly the list spans the whole library, folders included, so a
 * client that does not know folders keeps seeing every document; the two folder filters
 * exclude each other. Documents are always ordered by their last change, newest first, so the
 * inherited sortBy and sortDirection are ignored. Turned into a query by
 * {@link com.korur.oba.shrine.document.specification.document.DocumentSpecification#filterBy}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-22
 * @updated 2026-12-11
 */
@Schema(description = "Paging and filters of the document list; sortBy and sortDirection are ignored")
public class DocumentQueryRequest extends QueryRequest {

    /**
     * Only documents of this relation; null for every owner.
     */
    @Schema(description = "Only documents of this relation", nullable = true,
            example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
    private UUID relationId;

    /**
     * Only documents this legal entity issues; null for every legal entity.
     */
    @Schema(description = "Only documents of this legal entity", nullable = true,
            example = "2c4e6a8b-1d3f-4a5b-8c7d-9e0f1a2b3c4d")
    private UUID legalEntityId;

    /**
     * Only documents in this language; null for every language.
     */
    @Schema(description = "Only documents in this language", nullable = true, example = "NL")
    private DocumentLanguage language;

    /**
     * Only documents of this type; null for every type.
     */
    @Schema(description = "Only documents of this type", nullable = true, example = "PROPOSAL")
    private DocumentType type;

    /**
     * Part of the title, case ignored. A blank value is refused, so the client sends null.
     */
    @Schema(description = "Part of the title, case ignored; absent for every document, never blank",
            nullable = true, example = "proposal")
    @NullOrNotBlank(message = DocumentConstant.SEARCH_BLANK_MESSAGE)
    @Size(max = DocumentConstant.SEARCH_MAX_LENGTH, message = DocumentConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Only documents filed directly in this folder, subfolders not included; null for every
     * folder. A folder that is not the organization's answers 404.
     */
    @Schema(description = "Only documents filed directly in this folder; not together with rootOnly",
            nullable = true, example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
    private UUID folderId;

    /**
     * True for only the documents at the root of the library, outside every folder; null or
     * false for every document.
     */
    @Schema(description = "True for only the documents outside every folder; not together with folderId",
            nullable = true, example = "true")
    private Boolean rootOnly;

    public UUID getRelationId() {
        return relationId;
    }

    public void setRelationId(UUID relationId) {
        this.relationId = relationId;
    }

    public UUID getLegalEntityId() {
        return legalEntityId;
    }

    public void setLegalEntityId(UUID legalEntityId) {
        this.legalEntityId = legalEntityId;
    }

    public DocumentLanguage getLanguage() {
        return language;
    }

    public void setLanguage(DocumentLanguage language) {
        this.language = language;
    }

    public DocumentType getType() {
        return type;
    }

    public void setType(DocumentType type) {
        this.type = type;
    }

    public String getSearch() {
        return search;
    }

    public void setSearch(String search) {
        this.search = search;
    }

    public UUID getFolderId() {
        return folderId;
    }

    public void setFolderId(UUID folderId) {
        this.folderId = folderId;
    }

    public Boolean getRootOnly() {
        return rootOnly;
    }

    public void setRootOnly(Boolean rootOnly) {
        this.rootOnly = rootOnly;
    }

    /**
     * Purpose:
     * Refuses a request for one folder and for the root at once.
     *
     * Bigger picture:
     * Such a request can match no document and points at a client mistake, so it answers 422.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @return true unless both folderId and rootOnly=true are given
     */
    @Schema(hidden = true)
    @AssertTrue(message = DocumentConstant.FOLDER_FILTER_CONFLICT_MESSAGE)
    public boolean isFolderFilterUnambiguous() {
        return folderId == null || !Boolean.TRUE.equals(rootOnly);
    }

    @Override
    protected Class<?> getSortEntityClass() {
        return Document.class;
    }

    /**
     * Last changed first, with the id as tie-breaker.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, DocumentConstant.FIELD_UPDATED_AT)
                .and(Sort.by(Sort.Direction.DESC, DocumentConstant.FIELD_ID));
    }

    /**
     * The list keeps one fixed order, so every sortBy falls back to defaultSort().
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
