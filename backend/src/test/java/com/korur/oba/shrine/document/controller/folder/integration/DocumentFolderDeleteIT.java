package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves that DELETE /document-folders/{folderId} removes only an empty folder, and answers 404 for
 * a missing or foreign folder and 403 to a GUEST and to a member without Otak access.
 *
 * Bigger picture:
 * Runs through the real security chain and database, so the existsInFolder query and the
 * subfolder check run on real rows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
class DocumentFolderDeleteIT extends AbstractDocumentFolderIT {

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
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "folderdeleteadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "folderdeletemember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "folderdeleteguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "folderdeleteother");
    }

    /**
     * Purpose:
     * Counts the stored rows of one folder.
     *
     * Bigger picture:
     * Proves from the database, not the response, whether a folder is gone or stayed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId the folder
     * @return 1 when the folder is stored, 0 when it is gone
     */
    private int folderRows(UUID folderId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.document_folders WHERE id = ?",
                Integer.class, folderId);
    }

    /**
     * Purpose:
     * Proves that an empty folder is deleted with 204.
     *
     * Bigger picture:
     * The delete passes only when the document existence query answers false, so this proves that answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("An empty folder is deleted with 204, which proves the document existence query answers false")
    void delete_emptyFolder_answers204() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Empty"), null);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isNoContent());
        assertThat(folderRows(folderId)).isZero();
    }

    /**
     * Purpose:
     * Proves that a folder holding a document answers 409 DOC_STA_004 and stays.
     *
     * Bigger picture:
     * A delete must never take documents with it, and the real existsInFolder query finds the document.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder that holds a document answers 409 DOC_STA_004 through the document existence query")
    void delete_folderWithDocument_answers409() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        createDocumentInFolder(tenant, admin, folderId);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_004"));
        assertThat(folderRows(folderId)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Proves that a folder holding a subfolder answers 409 DOC_STA_004 and both stay.
     *
     * Bigger picture:
     * A delete removes one folder, never a subtree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder that holds a subfolder answers 409 DOC_STA_004 and both stay")
    void delete_folderWithSubfolder_answers409() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID subfolderId = createFolder(tenant, admin, uniqueName("2026"), folderId);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_004"));
        assertThat(folderRows(folderId)).isEqualTo(1);
        assertThat(folderRows(subfolderId)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Proves that a folder whose only document sits in a subfolder is refused because of the subfolder.
     *
     * Bigger picture:
     * Only direct documents are counted, so the subfolder check is what guards deeper documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder whose only document sits in a subfolder is still refused because of the subfolder")
    void delete_documentOnlyInSubfolder_answers409() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID subfolderId = createFolder(tenant, admin, uniqueName("2026"), folderId);
        createDocumentInFolder(tenant, admin, subfolderId);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_004"));
    }

    /**
     * Purpose:
     * Proves that a parent folder can be deleted once its subfolder is deleted.
     *
     * Bigger picture:
     * A user empties a tree from the bottom up, one folder at a time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("After its subfolder is deleted, the parent folder can be deleted")
    void delete_afterSubfolderDeleted_answers204() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID subfolderId = createFolder(tenant, admin, uniqueName("2026"), folderId);
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + subfolderId), member.jwt(), null))
                .andExpect(status().isNoContent());

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isNoContent());
        assertThat(folderRows(folderId)).isZero();
    }

    /**
     * Purpose:
     * Proves that a missing and a foreign folder answer 404 DOC_NOT_003 and the foreign folder stays.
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
    @DisplayName("A missing folder and a foreign folder answer 404 DOC_NOT_003 and the foreign folder stays")
    void delete_missingOrForeign_answers404() throws Exception {
        // Arrange
        UUID foreignFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + UUID.randomUUID()), member.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + foreignFolderId), member.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        assertThat(folderRows(foreignFolderId)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Proves that a GUEST is refused with 403 on a delete and the folder stays.
     *
     * Bigger picture:
     * A GUEST may read the library but must never remove a folder from it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A GUEST is refused with 403 on delete")
    void guest_delete_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), guest.jwt(), null))
                .andExpect(status().isForbidden());
        assertThat(folderRows(folderId)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Proves that a member of an organization without Otak access is refused with 403 APP_SEC_001 on a delete.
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
    @DisplayName("A member without Otak access is refused with 403 and APP_SEC_001 on delete")
    void memberWithoutOtakAccess_delete_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'OTAK'::shrine_app_grant_app_enum",
                tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        assertThat(folderRows(folderId)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Proves that a delete without a token answers 401.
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
    @DisplayName("A request without a token answers 401 on delete")
    void withoutToken_delete_answers401() throws Exception {
        mockMvc.perform(delete(FOLDERS_PATH + "/" + UUID.randomUUID()).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }
}
