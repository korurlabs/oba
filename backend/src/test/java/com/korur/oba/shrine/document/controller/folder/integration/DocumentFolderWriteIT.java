package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves that POST /document-folders creates trimmed, sibling-unique folders and answers 404 for a
 * missing or foreign parent and 422 for an invalid name.
 *
 * Bigger picture:
 * Runs through the real security chain and database, so the unique index and validation are real.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
class DocumentFolderWriteIT extends AbstractDocumentFolderIT {

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person guest;
    private Person otherAdmin;

    /**
     * Purpose:
     * Creates two organizations with an admin, a member and a guest in the first and an admin in the second.
     *
     * Bigger picture:
     * Gives every test the roles and the foreign organization it needs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "folderwriteadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "folderwritemember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "folderwriteguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "folderwriteother");
    }

    /**
     * Purpose:
     * Proves that a member creates a root folder and the answer names the caller and zero documents.
     *
     * Bigger picture:
     * Members file documents, so they must be able to make folders.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A member creates a folder at the root and the answer names the caller and zero documents")
    void member_createAtRoot_answers201() throws Exception {
        // Arrange
        String name = uniqueName("Root");

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), member.jwt(), createBody(name, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Document folder created successfully"))
                .andExpect(jsonPath("$.data.id").isNotEmpty())
                .andExpect(jsonPath("$.data.name").value(name))
                .andExpect(jsonPath("$.data.parentId").doesNotExist())
                .andExpect(jsonPath("$.data.documentCount").value(0))
                .andExpect(jsonPath("$.data.updatedBy.id").value(member.user().getId().toString()))
                .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());
    }

    /**
     * Purpose:
     * Proves that a folder is created under a parent of the organization.
     *
     * Bigger picture:
     * Nesting is how the library becomes a tree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder is created under a parent of the organization")
    void createUnderParent_answers201WithParentId() throws Exception {
        // Arrange
        UUID parentId = createFolder(tenant, admin, uniqueName("Parent"), null);

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("2026", parentId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.parentId").value(parentId.toString()))
                .andExpect(jsonPath("$.data.name").value("2026"));
    }

    /**
     * Purpose:
     * Proves that the name is stored trimmed.
     *
     * Bigger picture:
     * Spaces around a name must not make two siblings look different.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("The name is stored trimmed")
    void createWithSurroundingSpaces_storesTrimmedName() throws Exception {
        // Arrange
        String name = uniqueName("Trimmed");

        // Act
        MvcResult result = mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(),
                createBody("   " + name + "   ", null))).andExpect(status().isCreated()).andReturn();

        // Assert
        assertThat(read(result, "$.data.name")).isEqualTo(name);
        String stored = jdbcTemplate.queryForObject("SELECT name FROM shrine.document_folders WHERE id = ?::uuid",
                String.class, read(result, "$.data.id"));
        assertThat(stored).isEqualTo(name);
    }

    /**
     * Purpose:
     * Proves that a root name taken in another case answers 409 DOC_STA_003.
     *
     * Bigger picture:
     * Root folders are siblings, so their names must be unique as well.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A sibling at the root with the same name in another case answers 409 DOC_STA_003")
    void createAtRoot_nameTakenIgnoringCase_answers409() throws Exception {
        // Arrange
        String name = uniqueName("Contracts");
        createFolder(tenant, admin, name, null);

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody(name.toUpperCase(), null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_003"));
    }

    /**
     * Purpose:
     * Proves that a name taken under the same parent in another case answers 409 DOC_STA_003.
     *
     * Bigger picture:
     * Two siblings with one name would make the folder path ambiguous.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A sibling under the same parent with the same name in another case answers 409 DOC_STA_003")
    void createUnderParent_nameTakenIgnoringCase_answers409() throws Exception {
        // Arrange
        UUID parentId = createFolder(tenant, admin, uniqueName("Parent"), null);
        createFolder(tenant, admin, "Invoices", parentId);

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("invoices", parentId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_003"));
    }

    /**
     * Purpose:
     * Proves that the same name may exist under different parents and at the root.
     *
     * Bigger picture:
     * Uniqueness holds among siblings only, as in a file system.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("The same name may exist under different parents and at the root")
    void sameNameUnderDifferentParents_isAllowed() throws Exception {
        // Arrange
        UUID firstParent = createFolder(tenant, admin, uniqueName("First"), null);
        UUID secondParent = createFolder(tenant, admin, uniqueName("Second"), null);
        createFolder(tenant, admin, "Shared", firstParent);

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("Shared", secondParent)))
                .andExpect(status().isCreated());
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("Shared", null)))
                .andExpect(status().isCreated());
    }

    /**
     * Purpose:
     * Proves that another organization may use the same root name.
     *
     * Bigger picture:
     * Organizations never see or block each other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("Another organization may use the same root name")
    void sameRootNameInAnotherOrganization_isAllowed() throws Exception {
        // Arrange
        String name = uniqueName("Cross");
        createFolder(tenant, admin, name, null);

        // Act and assert
        mockMvc.perform(in(otherTenant, post(FOLDERS_PATH), otherAdmin.jwt(), createBody(name, null)))
                .andExpect(status().isCreated());
    }

    /**
     * Purpose:
     * Proves that a parent that does not exist answers 404 DOC_NOT_003.
     *
     * Bigger picture:
     * A folder must never hang under a missing folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A parent that does not exist answers 404 DOC_NOT_003")
    void createUnderMissingParent_answers404() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("Orphan", UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

    /**
     * Purpose:
     * Proves that a parent of another organization answers 404 DOC_NOT_003.
     *
     * Bigger picture:
     * A guessed id of another organization must look the same as a missing one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A parent of another organization answers 404 DOC_NOT_003")
    void createUnderForeignParent_answers404() throws Exception {
        // Arrange
        UUID foreignParent = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("Intruder", foreignParent)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

    /**
     * Purpose:
     * Proves that a blank name answers 422 GEN_VAL_001.
     *
     * Bigger picture:
     * A folder without a name could not be told apart in the tree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A blank name answers 422 GEN_VAL_001")
    void createWithBlankName_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("   ", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    /**
     * Purpose:
     * Proves that a name with a slash answers 422 GEN_VAL_001.
     *
     * Bigger picture:
     * A slash would make a folder name read as a path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A name with a slash answers 422 GEN_VAL_001")
    void createWithSlash_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("a/b", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    /**
     * Purpose:
     * Proves that a name with a backslash answers 422 GEN_VAL_001.
     *
     * Bigger picture:
     * A backslash would make a folder name read as a path on Windows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A name with a backslash answers 422 GEN_VAL_001")
    void createWithBackslash_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("a\\\\b", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    /**
     * Purpose:
     * Proves that 101 characters answer 422 and 100 characters are created.
     *
     * Bigger picture:
     * The limit matches the column size, so a valid name always fits.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A name of 101 characters answers 422 and a name of 100 characters is created")
    void createWithNameLength_limitIs100() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("x".repeat(101), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("y".repeat(100), null)))
                .andExpect(status().isCreated());
    }

    /**
     * Purpose:
     * Proves that a request without a name answers 422 GEN_VAL_001.
     *
     * Bigger picture:
     * The name is the only required field of a folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A request without a name answers 422 GEN_VAL_001")
    void createWithoutName_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), "{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }
}
