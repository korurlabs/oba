package com.korur.oba.shrine.document.repository.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.enums.common.DocumentType;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.document.repository.document.DocumentRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves on Postgres that the file documents migration and the Document entity agree, and that
 * the table rules hold: an HTML row keeps its owner fields and no file columns, a FILE row keeps
 * its file columns and no owner fields, a half-filled row is refused, a SharePoint item id is
 * unique per organization, a negative size is refused, and titles take 255 characters.
 *
 * Bigger picture:
 * The table keeps the two document kinds apart even when a service check is missed, so these
 * rules are proven on the real database and not on a mock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
class DocumentKindSchemaIT extends ObaIntegrationTest {

    @Autowired
    private DocumentRepository documentRepository;

    private Organization organization;
    private Organization otherOrganization;
    private UUID legalEntityId;
    private final UUID editorId = UUID.randomUUID();

    /**
     * Purpose:
     * Creates two organizations and a legal entity of the first for every test.
     *
     * Bigger picture:
     * The second organization lets the tests prove the item id is unique per organization only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
        legalEntityId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.legal_entities (id, organization_id, short_name, legal_name, country) "
                + "VALUES (?, ?, 'Korur', 'Korur B.V.', 'NLD')", legalEntityId, organization.getId());
    }

    /**
     * Purpose:
     * Builds a valid FILE document of an organization, the item id as given.
     *
     * Bigger picture:
     * Tests change one field of this document to prove one table rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private Document fileDocument(Organization owner, String sourceItemId) {
        return Document.builder().organizationId(owner.getId()).kind(DocumentKind.FILE).title("Plan.pdf")
                .fileBlobUrl("https://blob/plan.pdf").fileName("Plan.pdf").contentType("application/pdf")
                .fileSize(12L).sourceItemId(sourceItemId).sourceModifiedAt(Instant.parse("2026-01-02T03:04:05Z"))
                .sourceModifiedBy("Jan").createdById(editorId).updatedById(editorId).build();
    }

    /**
     * Purpose:
     * Inserts an HTML document row with plain SQL, the kind and the blob given.
     *
     * Bigger picture:
     * Writing past the entity lets the tests send rows the service would refuse, so the check constraint itself is proven.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private void insertHtml(String kind, String fileName) {
        jdbcTemplate.update("INSERT INTO shrine.documents (organization_id, legal_entity_id, entity_type, entity_id, "
                + "title, type, language, kind, file_name, created_by_id, updated_by_id) VALUES (?, ?, 'RELATION', ?, "
                + "'Proposal', 'PROPOSAL', 'EN', ?::shrine_document_kind_enum, ?, ?, ?)", organization.getId(),
                legalEntityId, UUID.randomUUID(), kind, fileName, editorId, editorId);
    }

    /**
     * Purpose:
     * Proves that a saved FILE document is read back with every field, so the entity maps every new column.
     *
     * Bigger picture:
     * A column the entity misses would silently lose data on every save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A FILE document is read back with every file field")
    void savedFileDocument_isReadBackWithEveryField() {
        // Arrange
        Document document = fileDocument(organization, "item-1");

        // Act
        Document saved = documentRepository.saveAndFlush(document);
        Document found = documentRepository.findByIdAndOrganizationId(saved.getId(), organization.getId())
                .orElseThrow();

        // Assert
        assertThat(found.getKind()).isEqualTo(DocumentKind.FILE);
        assertThat(found.getFileBlobUrl()).isEqualTo("https://blob/plan.pdf");
        assertThat(found.getFileName()).isEqualTo("Plan.pdf");
        assertThat(found.getContentType()).isEqualTo("application/pdf");
        assertThat(found.getFileSize()).isEqualTo(12L);
        assertThat(found.getSourceItemId()).isEqualTo("item-1");
        assertThat(found.getSourceModifiedAt()).isEqualTo(Instant.parse("2026-01-02T03:04:05Z"));
        assertThat(found.getSourceModifiedBy()).isEqualTo("Jan");
        assertThat(found.getLegalEntityId()).isNull();
        assertThat(found.getEntityType()).isNull();
        assertThat(found.getEntityId()).isNull();
        assertThat(found.getType()).isNull();
        assertThat(found.getLanguage()).isNull();
    }

    /**
     * Purpose:
     * Proves that an HTML document saved without stating its kind is stored as HTML.
     *
     * Bigger picture:
     * Existing code builds HTML documents without a kind and must keep working.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A builder that omits the kind creates an HTML document")
    void builderWithoutKind_createsHtmlDocument() {
        // Arrange
        Document document = Document.builder().organizationId(organization.getId()).legalEntityId(legalEntityId)
                .entityType(DocumentEntityType.RELATION)
                .entityId(UUID.randomUUID()).title("Proposal")
                .type(DocumentType.PROPOSAL)
                .language(DocumentLanguage.EN)
                .createdById(editorId).updatedById(editorId).build();

        // Act
        Document saved = documentRepository.saveAndFlush(document);

        // Assert
        assertThat(saved.getKind()).isEqualTo(DocumentKind.HTML);
    }

    /**
     * Purpose:
     * Proves that an HTML row that also fills a file column violates documents_kind_fields_check.
     *
     * Bigger picture:
     * A half-filled row would be unreadable for both kinds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("An HTML row with a file column is refused")
    void insertHtmlRow_withFileColumn_isRefused() {
        // Act and assert
        assertThatThrownBy(() -> insertHtml("HTML", "x.pdf")).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("documents_kind_fields_check");
    }

    /**
     * Purpose:
     * Proves that an HTML row with its five owner fields and no file column passes the check.
     *
     * Bigger picture:
     * Existing HTML documents must stay valid under the new constraint.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A valid HTML row is accepted")
    void insertHtmlRow_withoutFileColumns_isAccepted() {
        // Act
        insertHtml("HTML", null);

        // Assert
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.documents WHERE organization_id = ? "
                + "AND kind = 'HTML'", Integer.class, organization.getId());
        assertThat(count).isEqualTo(1);
    }

    /**
     * Purpose:
     * Proves that a FILE row that names a legal entity violates documents_kind_fields_check.
     *
     * Bigger picture:
     * A FILE document has no owner, so access never depends on one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A FILE row with an owner field is refused")
    void insertFileRow_withOwnerField_isRefused() {
        // Arrange
        Document document = fileDocument(organization, "item-2");
        document.setLegalEntityId(legalEntityId);

        // Act and assert
        assertThatThrownBy(() -> documentRepository.saveAndFlush(document))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("documents_kind_fields_check");
    }

    /**
     * Purpose:
     * Proves that a FILE row missing one required file column violates documents_kind_fields_check.
     *
     * Bigger picture:
     * Every FILE document must be downloadable under its name and type.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A FILE row without a content type is refused")
    void insertFileRow_withoutContentType_isRefused() {
        // Arrange
        Document document = fileDocument(organization, "item-3");
        document.setContentType(null);

        // Act and assert
        assertThatThrownBy(() -> documentRepository.saveAndFlush(document))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("documents_kind_fields_check");
    }

    /**
     * Purpose:
     * Proves that a negative file size violates documents_kind_fields_check.
     *
     * Bigger picture:
     * The import report sums sizes, so a negative one would corrupt the totals.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A FILE row with a negative size is refused")
    void insertFileRow_withNegativeSize_isRefused() {
        // Arrange
        Document document = fileDocument(organization, "item-4");
        document.setFileSize(-1L);

        // Act and assert
        assertThatThrownBy(() -> documentRepository.saveAndFlush(document))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("documents_kind_fields_check");
    }

    /**
     * Purpose:
     * Proves that a FILE row that also stores an HTML blob violates documents_kind_fields_check.
     *
     * Bigger picture:
     * A FILE document owns exactly one blob, so deleting it can not leak another.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A FILE row with an HTML blob is refused")
    void insertFileRow_withHtmlBlob_isRefused() {
        // Arrange
        Document document = fileDocument(organization, "item-5");
        document.setHtmlBlobUrl("https://blob/x.html");

        // Act and assert
        assertThatThrownBy(() -> documentRepository.saveAndFlush(document))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("documents_kind_fields_check");
    }

    /**
     * Purpose:
     * Proves that two documents of one organization can not share a SharePoint item id.
     *
     * Bigger picture:
     * The unique index is what stops a rerun or a race from copying a file twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A duplicate source item id in one organization is refused")
    void sameSourceItemId_inSameOrganization_isRefused() {
        // Arrange
        documentRepository.saveAndFlush(fileDocument(organization, "item-6"));

        // Act and assert
        assertThatThrownBy(() -> documentRepository.saveAndFlush(fileDocument(organization, "item-6")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("documents_organization_id_source_item_id_uk");
    }

    /**
     * Purpose:
     * Proves that another organization may store a document with the same SharePoint item id.
     *
     * Bigger picture:
     * Item ids are unique per library, so two organizations importing must never block each other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("The same source item id in another organization is accepted")
    void sameSourceItemId_inOtherOrganization_isAccepted() {
        // Arrange
        documentRepository.saveAndFlush(fileDocument(organization, "item-8"));

        // Act
        Document saved = documentRepository.saveAndFlush(fileDocument(otherOrganization, "item-8"));

        // Assert
        assertThat(saved.getOrganizationId()).isEqualTo(otherOrganization.getId());
        assertThat(saved.getSourceItemId()).isEqualTo("item-8");
    }

    /**
     * Purpose:
     * Proves that the unique index is partial: many documents may have a null item id.
     *
     * Bigger picture:
     * Only imported files carry an item id; the others must not block each other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("Documents without a source item id never collide")
    void fileDocuments_withoutSourceItemId_areNotUnique() {
        // Act
        documentRepository.saveAndFlush(fileDocument(organization, null));
        documentRepository.saveAndFlush(fileDocument(organization, null));

        // Assert
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.documents WHERE organization_id = ?",
                Integer.class, organization.getId());
        assertThat(count).isEqualTo(2);
    }

    /**
     * Purpose:
     * Proves that the title column and the entity accept 255 characters.
     *
     * Bigger picture:
     * SharePoint file names go up to 255 characters and become titles.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A title of 255 characters is stored")
    void title_with255Characters_isStored() {
        // Arrange
        Document document = fileDocument(organization, "item-7");
        document.setTitle("t".repeat(255));

        // Act
        Document saved = documentRepository.saveAndFlush(document);

        // Assert
        assertThat(saved.getTitle()).hasSize(255);
    }
}
