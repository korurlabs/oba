package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves that PATCH /document-folders/{folderId}/parent moves a folder to the root or under another
 * folder, never into its own subtree and never onto a taken name, and answers 404 for a missing or
 * foreign folder or parent and 403 to a GUEST and to a member without Otak access.
 *
 * Bigger picture:
 * Runs through the real security chain and database, so the locking tree read and the name check are real.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
class DocumentFolderMoveIT extends AbstractDocumentFolderIT {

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
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "foldermoveadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "foldermovemember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "foldermoveguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "foldermoveother");
    }

    /**
     * Purpose:
     * Builds the JSON body of a folder move.
     *
     * Bigger picture:
     * Sends an explicit null parentId for a move to the root, as clients do.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param parentId the new parent, or null for the root
     * @return the JSON body
     */
    private String moveBody(UUID parentId) {
        if (parentId == null) {
            return "{\"parentId\":null}";
        }
        return "{\"parentId\":\"" + parentId + "\"}";
    }

    /**
     * Purpose:
     * Reads the stored parent of a folder.
     *
     * Bigger picture:
     * Proves from the database, not the response, where a folder sits after a move or a refusal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId the folder
     * @return the parent id as text, or null for a root folder
     */
    private String storedParent(UUID folderId) {
        return jdbcTemplate.queryForObject("SELECT parent_id::text FROM shrine.document_folders WHERE id = ?",
                String.class, folderId);
    }

    /**
     * Purpose:
     * Proves that a subfolder moved to the root loses its parent and names the caller as editor.
     *
     * Bigger picture:
     * The root is a valid target, so a folder can leave every other folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A subfolder moved to the root answers 200 with no parent and the caller as editor")
    void move_toRoot_clearsParent() throws Exception {
        // Arrange
        UUID parentId = createFolder(tenant, admin, uniqueName("Parent"), null);
        UUID folderId = createFolder(tenant, admin, uniqueName("Child"), parentId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Document folder moved successfully"))
                .andExpect(jsonPath("$.data.id").value(folderId.toString()))
                .andExpect(jsonPath("$.data.parentId").doesNotExist())
                .andExpect(jsonPath("$.data.updatedBy.id").value(member.userId()));
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a folder moved under another folder is stored there and keeps its subfolders.
     *
     * Bigger picture:
     * A move changes one parent link, so the whole subtree travels with the folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder moved under another folder is stored there and its subfolders move with it")
    void move_underAnotherFolder_storesParentAndKeepsSubfolders() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID subfolderId = createFolder(tenant, admin, uniqueName("2026"), folderId);
        UUID targetId = createFolder(tenant, admin, uniqueName("Archive"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(targetId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentId").value(targetId.toString()));
        assertThat(storedParent(folderId)).isEqualTo(targetId.toString());
        assertThat(storedParent(subfolderId)).isEqualTo(folderId.toString());
    }

    /**
     * Purpose:
     * Proves that the moved folder answers its direct document count.
     *
     * Bigger picture:
     * Clients replace the folder row with the body, so the count must stay right.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("The moved folder answers its direct document count")
    void move_answersDirectDocumentCount() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID targetId = createFolder(tenant, admin, uniqueName("Archive"), null);
        createDocumentInFolder(tenant, admin, folderId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(targetId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentCount").value(1));
    }

    /**
     * Purpose:
     * Proves that a move under the current parent answers 200.
     *
     * Bigger picture:
     * The folder's own name under its own parent must not count as taken.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("Moving a folder under its current parent answers 200")
    void move_underCurrentParent_answers200() throws Exception {
        // Arrange
        UUID parentId = createFolder(tenant, admin, uniqueName("Parent"), null);
        UUID folderId = createFolder(tenant, admin, uniqueName("Child"), parentId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(),
                moveBody(parentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentId").value(parentId.toString()));
    }

    /**
     * Purpose:
     * Proves that a folder moved into itself answers 422 DOC_VAL_006 and stays where it is.
     *
     * Bigger picture:
     * A folder that is its own parent would cut itself off from the tree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder moved into itself answers 422 DOC_VAL_006 and stays where it is")
    void move_intoItself_answers422() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(),
                moveBody(folderId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_006"));
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a folder moved into its child or a deeper descendant answers 422 DOC_VAL_006.
     *
     * Bigger picture:
     * Such a move would make a cycle and cut the subtree off from the root.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder moved into its own child or deeper descendant answers 422 DOC_VAL_006")
    void move_intoOwnSubtree_answers422() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID childId = createFolder(tenant, admin, uniqueName("2026"), folderId);
        UUID grandchildId = createFolder(tenant, admin, uniqueName("Q1"), childId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(),
                moveBody(childId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_006"));
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(),
                moveBody(grandchildId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_006"));
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a name already taken under the new parent, case ignored, answers 409 DOC_STA_003.
     *
     * Bigger picture:
     * Siblings stay unique by name however a folder arrives under its parent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A name a folder under the new parent already has answers 409 DOC_STA_003, case ignored")
    void move_nameTakenUnderNewParent_answers409() throws Exception {
        // Arrange
        UUID targetId = createFolder(tenant, admin, uniqueName("Archive"), null);
        String name = uniqueName("Contracts");
        createFolder(tenant, admin, name.toUpperCase(), targetId);
        UUID folderId = createFolder(tenant, admin, name, null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(targetId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_003"));
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a missing or foreign folder and a missing or foreign parent answer 404 DOC_NOT_003.
     *
     * Bigger picture:
     * Another organization's folders must look the same as folders that do not exist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A missing folder, a foreign folder, a missing parent and a foreign parent answer 404 DOC_NOT_003")
    void move_missingOrForeign_answers404() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID foreignFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + UUID.randomUUID() + "/parent"), member.jwt(),
                moveBody(null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + foreignFolderId + "/parent"), member.jwt(),
                moveBody(null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(),
                moveBody(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(),
                moveBody(foreignFolderId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a GUEST is refused with 403 on a move and the folder stays where it is.
     *
     * Bigger picture:
     * A GUEST may read the library but must never change its tree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A GUEST is refused with 403 on move")
    void guest_move_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), guest.jwt(), moveBody(null)))
                .andExpect(status().isForbidden());
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a member of an organization without Otak access is refused with 403 APP_SEC_001 on a move.
     *
     * Bigger picture:
     * Folders belong to Otak, so the app grant guards them like documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A member without Otak access is refused with 403 and APP_SEC_001 on move")
    void memberWithoutOtakAccess_move_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'OTAK'::shrine_app_grant_app_enum",
                tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        assertThat(storedParent(folderId)).isNull();
    }

    /**
     * Purpose:
     * Proves that a move without a token answers 401.
     *
     * Bigger picture:
     * The login gate runs before any folder rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A request without a token answers 401 on move")
    void withoutToken_move_answers401() throws Exception {
        mockMvc.perform(patch(FOLDERS_PATH + "/" + UUID.randomUUID() + "/parent")
                .header("X-Organization-ID", tenant.id()).contentType("application/json").content(moveBody(null)))
                .andExpect(status().isUnauthorized());
    }
}
