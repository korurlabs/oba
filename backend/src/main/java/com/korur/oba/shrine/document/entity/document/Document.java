package com.korur.oba.shrine.document.entity.document;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.enums.common.DocumentType;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;

/**
 * Purpose:
 * Entity representing a document, a row of shrine.documents: a living business document (a
 * proposal, an NDA, a report, a contract) of one owner, issued by a legal entity of the
 * organization. Like a template it holds a designed HTML file and the PDF rendered from it,
 * which people replace as often as they like.
 *
 * Bigger picture:
 * Owner. entityType and entityId name the owner without a foreign key, as on attachments;
 * access to the document is access to the owner (see {@link DocumentEntityType}).
 *
 * Organization scoping. Every lookup goes through
 * {@link com.korur.oba.shrine.document.repository.document.DocumentRepository#findByIdAndOrganizationId}
 * or the organization filter of
 * {@link com.korur.oba.shrine.document.specification.document.DocumentSpecification}. The
 * composite foreign key on (legal_entity_id, organization_id) keeps a document from naming
 * another organization's company and refuses the delete of a legal entity it names.
 *
 * Snapshots. Attaching a document to a mail stores a copy of its PDF as an attachment with
 * document_id set. The copy has its own blob, so replacing the files here never changes what
 * a relation received; deleting the document sets document_id of its snapshots to null.
 *
 * Kinds. A document is HTML (the fields above) or FILE (one stored file of any type, no owner,
 * legal entity, type or language), see {@link DocumentKind}; the table check keeps the two apart.
 *
 * Blob lifecycle. The two blobs belong to this row alone and are removed by
 * {@link com.korur.oba.shrine.document.service.document.impl.DocumentServiceImpl} once the
 * row no longer points at them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-22
 * @updated 2026-12-16
 * @see com.korur.oba.shrine.document.service.document.DocumentQueryService
 */
@Entity
@Table(name = "documents", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Document extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the document, set once on create from the checked request header.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Legal entity of the organization that issues the document; checked on every write. Null on a
     * FILE document.
     */
    @Column(name = "legal_entity_id", nullable = true)
    private UUID legalEntityId;

    /**
     * Owner of the document, of the kind entityType names; set once on create. Null on a FILE
     * document.
     */
    @Column(name = "entity_id", nullable = true, updatable = false)
    private UUID entityId;

    /**
     * Template the document was created from, for provenance only; null for a document made
     * from a local file, and set to null by the database when the template is deleted.
     */
    @Column(name = "template_id", updatable = false)
    private UUID templateId;

    /**
     * Folder of the organization the document is filed in; null files it at the root of the
     * library. The composite foreign key on (folder_id, organization_id) keeps it in a folder of
     * its own organization.
     */
    @Column(name = "folder_id")
    private UUID folderId;

    /**
     * Title shown in lists, stored trimmed; also the file name of its PDF snapshots.
     */
    @Column(name = "title", length = 255, nullable = false)
    private String title;

    /**
     * Unsigned URL of the HTML blob; null until the files are stored.
     */
    @Column(name = "html_blob_url", length = 500)
    private String htmlBlobUrl;

    /**
     * Unsigned URL of the PDF blob; null until the files are stored.
     */
    @Column(name = "pdf_blob_url", length = 500)
    private String pdfBlobUrl;

    /** Unsigned URL of the stored file; set on a FILE document, null on an HTML one. */
    @Column(name = "file_blob_url", length = 500, nullable = true)
    private String fileBlobUrl;

    /** Original file name of a FILE document, with its extension. */
    @Column(name = "file_name", length = 255, nullable = true)
    private String fileName;

    /** Content type of the stored file of a FILE document. */
    @Column(name = "content_type", length = 100, nullable = true)
    private String contentType;

    /** Size in bytes of the stored file of a FILE document. */
    @Column(name = "file_size", nullable = true)
    private Long fileSize;

    /**
     * Id of the file in the SharePoint library it was imported from; unique per organization, so
     * a rerun of the import skips it. Null on a document that was not imported.
     */
    @Column(name = "source_item_id", length = 100, nullable = true, updatable = false)
    private String sourceItemId;

    /** When the file was last modified in the source library. */
    @Column(name = "source_modified_at", nullable = true, updatable = false)
    private Instant sourceModifiedAt;

    /** Who last modified the file in the source library, as the source names them. */
    @Column(name = "source_modified_by", length = 255, nullable = true, updatable = false)
    private String sourceModifiedBy;

    /**
     * User who created the document, set once on create.
     */
    @Column(name = "created_by_id", nullable = false, updatable = false)
    private UUID createdById;

    /**
     * User who changed the fields or files last; with updatedAt it tells who edited it when.
     */
    @Column(name = "updated_by_id", nullable = false)
    private UUID updatedById;

    // -------------Enums-----------//

    /**
     * HTML or FILE; set once on create. A builder that does not state it creates an HTML
     * document, the only kind that existed before FILE.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private DocumentKind kind = DocumentKind.HTML;

    /**
     * Kind of owner; set once on create. Null on a FILE document.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "entity_type", nullable = true, updatable = false)
    private DocumentEntityType entityType;

    /**
     * Kind of document; may change on update. Null on a FILE document.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = true)
    private DocumentType type;

    /**
     * Language the content is written in; may change on update. Null on a FILE document.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "language", nullable = true)
    private DocumentLanguage language;

    // -------------Derived-----------//

    /**
     * Tells whether both files are stored. Derived, not a column; both files are always
     * uploaded together, as on a template.
     *
     * @return true when the HTML and the PDF are stored
     */
    public boolean isReady() {
        return htmlBlobUrl != null && pdfBlobUrl != null;
    }
}
