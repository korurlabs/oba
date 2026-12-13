package com.korur.oba.shrine.document.repository.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.projection.folder.DocumentFolderCountProjection;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Proves on Postgres that the document folders migration and the entity agree, and that the
 * repository queries and the table rules hold: sibling names are unique with case ignored
 * (the root included), a name is stored trimmed and not empty, a folder sits under a parent
 * of its own organization, a folder with subfolders can not be deleted, and deleting an
 * organization removes its whole folder tree.
 */
class DocumentFolderSchemaIT extends ObaIntegrationTest {

    @Autowired
    private DocumentFolderRepository documentFolderRepository;

    private Organization organization;
    private Organization otherOrganization;
    private final UUID editorId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    private UUID insertFolder(Organization owner, UUID parentId, String name) {
        return jdbcTemplate.queryForObject("INSERT INTO shrine.document_folders (organization_id, parent_id, name, "
                + "created_by_id, updated_by_id) VALUES (?, ?, ?, ?, ?) RETURNING id", UUID.class,
                owner.getId(), parentId, name, editorId, editorId);
    }

    @Test
    @DisplayName("The entity maps every column of the table")
    void savedEntity_isReadBackWithEveryField() {
        // Arrange
        UUID parentId = insertFolder(organization, null, "Parent");
        DocumentFolder folder = DocumentFolder.builder().organizationId(organization.getId()).parentId(parentId)
                .name("Mapped").createdById(editorId).updatedById(editorId).build();

        // Act
        DocumentFolder saved = documentFolderRepository.saveAndFlush(folder);
        DocumentFolder found = documentFolderRepository
                .findByIdAndOrganizationId(saved.getId(), organization.getId()).orElseThrow();

        // Assert
        assertThat(found.getName()).isEqualTo("Mapped");
        assertThat(found.getParentId()).isEqualTo(parentId);
        assertThat(found.getOrganizationId()).isEqualTo(organization.getId());
        assertThat(found.getCreatedById()).isEqualTo(editorId);
        assertThat(found.getUpdatedById()).isEqualTo(editorId);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("A folder of another organization is not found by id")
    void findByIdAndOrganizationId_foreignOrganization_isEmpty() {
        // Arrange
        UUID folderId = insertFolder(organization, null, "Mine");

        // Act and assert
        assertThat(documentFolderRepository.findByIdAndOrganizationId(folderId, otherOrganization.getId()))
                .isEmpty();
        assertThat(documentFolderRepository.findByIdAndOrganizationId(folderId, organization.getId())).isPresent();
    }

    @Test
    @DisplayName("The list is by lowercase name then id, and holds only the organization's folders")
    void findAllOfOrganization_ordersByLowerNameAndScopesToOrganization() {
        // Arrange
        insertFolder(organization, null, "beta");
        insertFolder(organization, null, "Alpha");
        insertFolder(organization, null, "Gamma");
        insertFolder(otherOrganization, null, "Aardvark");

        // Act
        List<DocumentFolder> folders = documentFolderRepository.findAllOfOrganization(organization.getId());

        // Assert
        assertThat(folders).hasSize(3);
        assertThat(folders.get(0).getName()).isEqualTo("Alpha");
        assertThat(folders.get(1).getName()).isEqualTo("beta");
        assertThat(folders.get(2).getName()).isEqualTo("Gamma");
    }

    @Test
    @DisplayName("The count query returns one row for each folder with documents and none for an empty folder")
    void countDocumentsPerFolder_withoutDocuments_returnsNoRows() {
        // Arrange
        insertFolder(organization, null, "Empty");

        // Act
        List<DocumentFolderCountProjection> counts = documentFolderRepository
                .countDocumentsPerFolder(organization.getId());

        // Assert
        assertThat(counts).isEmpty();
    }

    @Test
    @DisplayName("Two root folders with the same name, case ignored, are refused")
    void rootSiblingsWithSameNameIgnoringCase_areRefused() {
        // Arrange
        insertFolder(organization, null, "Contracts");

        // Act and assert
        assertThatThrownBy(() -> insertFolder(organization, null, "CONTRACTS"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Two folders with the same name under one parent are refused")
    void siblingsUnderOneParentWithSameName_areRefused() {
        // Arrange
        UUID parentId = insertFolder(organization, null, "Parent");
        insertFolder(organization, parentId, "Same");

        // Act and assert
        assertThatThrownBy(() -> insertFolder(organization, parentId, "same"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("The same name is free under another parent and in another organization")
    void sameNameUnderOtherParentOrOrganization_isAllowed() {
        // Arrange
        UUID firstParent = insertFolder(organization, null, "First");
        UUID secondParent = insertFolder(organization, null, "Second");
        insertFolder(organization, firstParent, "Shared");

        // Act
        UUID underOtherParent = insertFolder(organization, secondParent, "Shared");
        UUID atRootOfOther = insertFolder(otherOrganization, null, "First");

        // Assert
        assertThat(underOtherParent).isNotNull();
        assertThat(atRootOfOther).isNotNull();
    }

    @Test
    @DisplayName("A name with surrounding spaces or an empty name is refused")
    void untrimmedOrEmptyName_isRefused() {
        assertThatThrownBy(() -> insertFolder(organization, null, " padded "))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertFolder(organization, null, ""))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("A folder under a parent of another organization is refused")
    void parentOfAnotherOrganization_isRefused() {
        // Arrange
        UUID foreignParent = insertFolder(otherOrganization, null, "Foreign");

        // Act and assert
        assertThatThrownBy(() -> insertFolder(organization, foreignParent, "Child"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("A folder that still has a subfolder can not be deleted")
    void deletingFolderWithSubfolder_isRefused() {
        // Arrange
        UUID parentId = insertFolder(organization, null, "Parent");
        insertFolder(organization, parentId, "Child");

        // Act and assert
        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM shrine.document_folders WHERE id = ?", parentId))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count("SELECT count(*) FROM shrine.document_folders WHERE id = ?", parentId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("Deleting an organization removes its whole folder tree and no other folder")
    void deletingOrganization_removesItsFolderTree() {
        // Arrange
        UUID parentId = insertFolder(organization, null, "Parent");
        UUID childId = insertFolder(organization, parentId, "Child");
        insertFolder(organization, childId, "Grandchild");
        insertFolder(otherOrganization, null, "Kept");

        // Act
        jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

        // Assert
        assertThat(count("SELECT count(*) FROM shrine.document_folders WHERE organization_id = ?",
                organization.getId())).isZero();
        assertThat(count("SELECT count(*) FROM shrine.document_folders WHERE organization_id = ?",
                otherOrganization.getId())).isEqualTo(1L);
    }

    @Test
    @DisplayName("Documents have a nullable folder column")
    void documentsTable_hasNullableFolderIdColumn() {
        // Act
        String nullable = jdbcTemplate.queryForObject("SELECT is_nullable FROM information_schema.columns "
                + "WHERE table_schema = 'shrine' AND table_name = 'documents' AND column_name = 'folder_id'",
                String.class);

        // Assert
        assertThat(nullable).isEqualTo("YES");
    }
}
