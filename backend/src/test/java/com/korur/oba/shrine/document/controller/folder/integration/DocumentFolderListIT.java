package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Proves, through the real security chain and the database, that GET /document-folders lists
 * the folders of the organization flat and by name with case ignored, counts the documents
 * filed directly in each folder, names the last editor, never shows a folder of another
 * organization, and answers 403 to a GUEST and to a member without Otak access.
 */
class DocumentFolderListIT extends AbstractOtakDocumentsIT {

    private static final String FOLDERS_PATH = "/document-folders";
    private static final String DOCUMENTS_PATH = "/documents";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person guest;
    private Person otherAdmin;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "folderadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "foldermember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "folderguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "folderother");
    }

    // ---- helpers ----

    private UUID insertFolder(Tenant owner, UUID parentId, String name, Person editor) {
        return jdbcTemplate.queryForObject("INSERT INTO shrine.document_folders (organization_id, parent_id, name, "
                + "created_by_id, updated_by_id) VALUES (?, ?, ?, ?, ?) RETURNING id", UUID.class,
                owner.organization().getId(), parentId, name, editor.user().getId(), editor.user().getId());
    }

    private String createDocumentInFolder(UUID folderId) throws Exception {
        String legalEntityId = createLegalEntity(tenant, admin, "Korur " + uniqueSuffix().substring(0, 6));
        String relationId = createRelation(tenant, admin, "Relation " + uniqueSuffix());
        String body = "{\"entityType\":\"RELATION\",\"entityId\":\"" + relationId + "\",\"legalEntityId\":\""
                + legalEntityId + "\",\"title\":\"Proposal\",\"type\":\"PROPOSAL\",\"language\":\"EN\"}";
        String documentId = read(mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), body))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        jdbcTemplate.update("UPDATE shrine.documents SET folder_id = ? WHERE id = ?::uuid", folderId, documentId);
        return documentId;
    }

    // ---- list ----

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

    @Test
    @DisplayName("The count of a folder is its direct documents only, and an empty folder counts zero")
    void list_countsDirectDocumentsPerFolder() throws Exception {
        // Arrange
        UUID parent = insertFolder(tenant, null, "Parent " + uniqueSuffix(), admin);
        UUID child = insertFolder(tenant, parent, "Child " + uniqueSuffix(), admin);
        UUID empty = insertFolder(tenant, null, "Empty " + uniqueSuffix(), admin);
        createDocumentInFolder(parent);
        createDocumentInFolder(child);
        createDocumentInFolder(child);

        // Act and assert
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + parent + "')].documentCount").value(1))
                .andExpect(jsonPath("$.data[?(@.id == '" + child + "')].documentCount").value(2))
                .andExpect(jsonPath("$.data[?(@.id == '" + empty + "')].documentCount").value(0));
    }

    @Test
    @DisplayName("A tenant without folders gets an empty list")
    void organizationWithoutFolders_returnsEmptyList() throws Exception {
        mockMvc.perform(in(otherTenant, get(FOLDERS_PATH), otherAdmin.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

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

    @Test
    @DisplayName("A GUEST is refused with 403")
    void guest_list_answers403() throws Exception {
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), guest.jwt(), null)).andExpect(status().isForbidden());
    }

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

    @Test
    @DisplayName("A caller who is not a member of the organization in the header is refused")
    void callerOfAnotherOrganization_list_isRefused() throws Exception {
        mockMvc.perform(in(tenant, get(FOLDERS_PATH), otherAdmin.jwt(), null)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A request without a token answers 401")
    void withoutToken_list_answers401() throws Exception {
        mockMvc.perform(get(FOLDERS_PATH).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }
}
