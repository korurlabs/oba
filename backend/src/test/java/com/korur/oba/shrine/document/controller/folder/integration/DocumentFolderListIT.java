package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves GET /document-folders end to end, through the real security chain and the database.
 *
 * Bigger picture:
 * Only this test proves that the role check, Otak access, organization scoping and counts work together.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
class DocumentFolderListIT extends AbstractDocumentFolderIT {

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person guest;
    private Person otherAdmin;

    /**
     * Purpose:
     * Creates two organizations and signs in an admin, a member and a guest of the first and an admin of the second.
     *
     * Bigger picture:
     * One fixture lets each test prove scoping and access.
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
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "folderadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "foldermember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "folderguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "folderother");
    }

    // ---- list ----

    /**
     * Purpose:
     * Proves that a member gets every folder in one flat list, ordered by name with case ignored.
     *
     * Bigger picture:
     * The client builds the tree from this list, so every folder must be in it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A member lists every folder flat, ordered by name with case ignored")
    void member_list_returnsFoldersByNameIgnoringCase() throws Exception {
        // Arrange
        UUID contracts = insertFolder(tenant, null, "contracts", admin);
        UUID archive = insertFolder(tenant, null, "Archive", admin);
        UUID zeta = insertFolder(tenant, null, "Zeta", admin);
        UUID nested = insertFolder(tenant, contracts, "2026", admin);

        // Act
        MvcResult result = mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Document folders retrieved successfully"))
                .andExpect(jsonPath("$.data.length()").value(4))
                .andReturn();

        // Assert
        assertThat(read(result, "$.data[0].id")).isEqualTo(nested.toString());
        assertThat(read(result, "$.data[0].parentId")).isEqualTo(contracts.toString());
        assertThat(read(result, "$.data[1].id")).isEqualTo(archive.toString());
        assertThat(read(result, "$.data[2].id")).isEqualTo(contracts.toString());
        assertThat(read(result, "$.data[3].id")).isEqualTo(zeta.toString());
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(jsonPath("$.data[1].parentId").doesNotExist());
    }

    /**
     * Purpose:
     * Proves that a folder shows its last editor and the time of its last change.
     *
     * Bigger picture:
     * Readers of a shared library need to see who changed a folder last and when.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A folder shows its last editor and the time of its last change")
    void list_showsUpdatedByAndUpdatedAt() throws Exception {
        // Arrange
        UUID folderId = insertFolder(tenant, null, "Editor " + uniqueSuffix(), admin);

        // Act and assert
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + folderId + "')].updatedBy.id")
                        .value(admin.user().getId().toString()))
                .andExpect(jsonPath("$.data[?(@.id == '" + folderId + "')].updatedBy.displayName")
                        .value(admin.email()))
                .andExpect(jsonPath("$.data[?(@.id == '" + folderId + "')].updatedAt").isNotEmpty());
    }

    /**
     * Purpose:
     * Proves that each folder counts only its direct documents, and an empty folder zero.
     *
     * Bigger picture:
     * Counting subfolders too would count one document in several folders.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("The count of a folder is its direct documents only, and an empty folder counts zero")
    void list_countsDirectDocumentsPerFolder() throws Exception {
        // Arrange
        UUID parent = insertFolder(tenant, null, "Parent " + uniqueSuffix(), admin);
        UUID child = insertFolder(tenant, parent, "Child " + uniqueSuffix(), admin);
        UUID empty = insertFolder(tenant, null, "Empty " + uniqueSuffix(), admin);
        createDocumentInFolder(tenant, admin, parent);
        createDocumentInFolder(tenant, admin, child);
        createDocumentInFolder(tenant, admin, child);

        // Act and assert
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + parent + "')].documentCount").value(1))
                .andExpect(jsonPath("$.data[?(@.id == '" + child + "')].documentCount").value(2))
                .andExpect(jsonPath("$.data[?(@.id == '" + empty + "')].documentCount").value(0));
    }

    /**
     * Purpose:
     * Proves that an organization without folders gets 200 with an empty list.
     *
     * Bigger picture:
     * A new library starts without folders, and the client must show it as empty, not as an error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A tenant without folders gets an empty list")
    void organizationWithoutFolders_returnsEmptyList() throws Exception {
        mockMvc.perform(in(otherTenant, get(FOLDERS_PATH), otherAdmin.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    /**
     * Purpose:
     * Proves that the list holds the folders of the header organization and none of another.
     *
     * Bigger picture:
     * Folder names can reveal clients and deals, so one organization never sees another's library.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("Folders of another organization are never listed")
    void list_doesNotShowFoldersOfAnotherOrganization() throws Exception {
        // Arrange
        UUID foreign = insertFolder(otherTenant, null, "Foreign " + uniqueSuffix(), otherAdmin);
        UUID own = insertFolder(tenant, null, "Own " + uniqueSuffix(), admin);

        // Act
        MvcResult result = mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        // Assert
        String body = result.getResponse().getContentAsString();
        assertThat(body).contains(own.toString()).doesNotContain(foreign.toString());
    }

    // ---- access ----

    /**
     * Purpose:
     * Proves that a GUEST of the organization is refused with 403.
     *
     * Bigger picture:
     * A guest must not see how the organization files its documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A GUEST is refused with 403")
    void guest_list_answers403() throws Exception {
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), guest.jwt(), null)).andExpect(status().isForbidden());
    }

    /**
     * Purpose:
     * Proves that a member without Otak access is refused with 403 and APP_SEC_001.
     *
     * Bigger picture:
     * The Otak app grant guards folders as it guards the documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A member without Otak access is refused with 403 and APP_SEC_001")
    void memberWithoutOtakAccess_list_answers403() throws Exception {
        // Arrange
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'OTAK'::shrine_app_grant_app_enum",
                tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
    }

    /**
     * Purpose:
     * Proves that a caller who is not a member of the organization in the header is refused with 403.
     *
     * Bigger picture:
     * Keeps a caller from reading another library by sending its organization id in the header.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A caller who is not a member of the organization in the header is refused")
    void callerOfAnotherOrganization_list_isRefused() throws Exception {
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), otherAdmin.jwt(), null)).andExpect(status().isForbidden());
    }

    /**
     * Purpose:
     * Proves that a request without a token is refused with 401.
     *
     * Bigger picture:
     * The folder list is never public; the login gate runs before any organization check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A request without a token answers 401")
    void withoutToken_list_answers401() throws Exception {
        mockMvc.perform(get(FOLDERS_PATH).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }
}
