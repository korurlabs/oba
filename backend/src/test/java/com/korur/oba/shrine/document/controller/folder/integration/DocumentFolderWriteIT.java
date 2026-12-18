package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves that POST /document-folders and PUT /document-folders/{folderId} create and rename
 * trimmed, sibling-unique folders, and answer 404 for a missing or foreign folder, 422 for an
 * invalid name and 403 to a GUEST and to a member without Otak access.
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
     * Builds the JSON body of a folder rename.
     *
     * Bigger picture:
     * Keeps the rename tests short and their bodies alike.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param name the new name
     * @return the JSON body
     */
    private String renameBody(String name) {
        return "{\"name\":\"" + name + "\"}";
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
     * Proves that 256 characters answer 422 and 255 characters are created.
     *
     * Bigger picture:
     * The limit matches the column size, so a valid name always fits, and it takes the 255 character
     * SharePoint folder names.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A name of 256 characters answers 422 and a name of 255 characters is created")
    void createWithNameLength_limitIs255() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("x".repeat(256), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("y".repeat(255), null)))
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

    /**
     * Purpose:
     * Proves that a member renames a folder, its parent stays and the caller becomes last editor.
     *
     * Bigger picture:
     * A rename changes only the name and records who changed it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A member renames a folder; its parent stays and the last editor is the caller")
    void member_rename_answers200() throws Exception {
        // Arrange
        UUID parentId = createFolder(tenant, admin, uniqueName("Parent"), null);
        UUID folderId = createFolder(tenant, admin, uniqueName("Old"), parentId);
        String newName = uniqueName("Renamed");

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), member.jwt(), renameBody(newName)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Document folder renamed successfully"))
                .andExpect(jsonPath("$.data.id").value(folderId.toString()))
                .andExpect(jsonPath("$.data.name").value(newName))
                .andExpect(jsonPath("$.data.parentId").value(parentId.toString()))
                .andExpect(jsonPath("$.data.updatedBy.id").value(member.user().getId().toString()));
    }

    /**
     * Purpose:
     * Proves that a folder may keep its own name.
     *
     * Bigger picture:
     * Saving an unchanged name must not collide with the folder itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder may keep its own name")
    void renameToOwnName_answers200() throws Exception {
        // Arrange
        String name = uniqueName("Same");
        UUID folderId = createFolder(tenant, admin, name, null);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody(name)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(name));
    }

    /**
     * Purpose:
     * Proves that a folder may change only the case of its name.
     *
     * Bigger picture:
     * Uniqueness ignores case, so the folder must not block itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder may change only the case of its name")
    void renameChangingOnlyCase_answers200() throws Exception {
        // Arrange
        String name = uniqueName("Case");
        UUID folderId = createFolder(tenant, admin, name, null);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody(name.toUpperCase())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(name.toUpperCase()));
    }

    /**
     * Purpose:
     * Proves that the rename answer carries the direct document count of the folder.
     *
     * Bigger picture:
     * A rename leaves the documents in place, so the client must not see zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("The rename answer carries the direct document count of the folder")
    void rename_answersCurrentDocumentCount() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Counted"), null);
        createDocumentInFolder(tenant, admin, folderId);
        createDocumentInFolder(tenant, admin, folderId);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody(uniqueName("After"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentCount").value(2));
    }

    /**
     * Purpose:
     * Proves that the name is stored trimmed on rename.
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
    @DisplayName("The name is stored trimmed on rename")
    void renameWithSurroundingSpaces_storesTrimmedName() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Before"), null);
        String name = uniqueName("Trimmed");

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody("  " + name + " ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(name));
    }

    /**
     * Purpose:
     * Proves that a name another sibling holds in another case answers 409 DOC_STA_003.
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
    @DisplayName("A name another sibling holds answers 409 DOC_STA_003")
    void renameToSiblingName_answers409() throws Exception {
        // Arrange
        String taken = uniqueName("Taken");
        createFolder(tenant, admin, taken, null);
        UUID folderId = createFolder(tenant, admin, uniqueName("Mine"), null);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody(taken.toLowerCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_003"));
    }

    /**
     * Purpose:
     * Proves that a name a folder under another parent holds is allowed.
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
    @DisplayName("A name that a folder under another parent holds is allowed")
    void renameToNameUnderAnotherParent_answers200() throws Exception {
        // Arrange
        UUID firstParent = createFolder(tenant, admin, uniqueName("First"), null);
        UUID secondParent = createFolder(tenant, admin, uniqueName("Second"), null);
        createFolder(tenant, admin, "Shared", firstParent);
        UUID folderId = createFolder(tenant, admin, "Other", secondParent);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody("Shared")))
                .andExpect(status().isOk());
    }

    /**
     * Purpose:
     * Proves that a folder that does not exist answers 404 DOC_NOT_003.
     *
     * Bigger picture:
     * A client with a stale tree gets a clear answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder that does not exist answers 404 DOC_NOT_003")
    void renameMissingFolder_answers404() throws Exception {
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + UUID.randomUUID()), admin.jwt(), renameBody("Any")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

    /**
     * Purpose:
     * Proves that a folder of another organization answers 404 DOC_NOT_003 and keeps its name.
     *
     * Bigger picture:
     * No caller may change or detect a folder of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder of another organization answers 404 DOC_NOT_003 and keeps its name")
    void renameForeignFolder_answers404() throws Exception {
        // Arrange
        String name = uniqueName("Foreign");
        UUID foreignId = createFolder(otherTenant, otherAdmin, name, null);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + foreignId), admin.jwt(), renameBody("Hijacked")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        String stored = jdbcTemplate.queryForObject("SELECT name FROM shrine.document_folders WHERE id = ?",
                String.class, foreignId);
        assertThat(stored).isEqualTo(name);
    }

    /**
     * Purpose:
     * Proves that a name with a slash or a blank name answers 422 GEN_VAL_001 on rename.
     *
     * Bigger picture:
     * A rename follows the same name rules as a create.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("An invalid name on rename answers 422 GEN_VAL_001")
    void renameWithInvalidName_answers422() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Valid"), null);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody("a/b")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody(" ")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    /**
     * Purpose:
     * Proves that a GUEST is refused with 403 on create and on rename.
     *
     * Bigger picture:
     * A GUEST may read the library but must never change it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A GUEST is refused with 403 on create and on rename")
    void guest_write_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), guest.jwt(), createBody("Nope", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), guest.jwt(), renameBody("Nope")))
                .andExpect(status().isForbidden());
    }

    /**
     * Purpose:
     * Proves that a member without Otak access is refused with 403 APP_SEC_001 on create and on rename.
     *
     * Bigger picture:
     * Folders follow Otak access, so the app grant gates every write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A member without Otak access is refused with 403 and APP_SEC_001 on create and on rename")
    void memberWithoutOtakAccess_write_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'OTAK'::shrine_app_grant_app_enum",
                tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), member.jwt(), createBody("Nope", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), member.jwt(), renameBody("Nope")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
    }

    /**
     * Purpose:
     * Proves that a request without a token answers 401 on create and on rename.
     *
     * Bigger picture:
     * The folder endpoints are never public.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A request without a token answers 401 on create and on rename")
    void withoutToken_write_answers401() throws Exception {
        mockMvc.perform(post(FOLDERS_PATH).header("X-Organization-ID", tenant.id())
                .contentType("application/json").content(createBody("Nope", null)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(FOLDERS_PATH + "/" + UUID.randomUUID()).header("X-Organization-ID", tenant.id())
                .contentType("application/json").content(renameBody("Nope")))
                .andExpect(status().isUnauthorized());
    }
}
