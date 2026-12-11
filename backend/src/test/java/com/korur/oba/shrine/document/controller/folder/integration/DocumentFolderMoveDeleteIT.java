package com.korur.oba.shrine.document.controller.folder.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Proves, through the real security chain and the database, that PATCH /document-folders/{folderId}/parent
 * moves a folder (to the root, under another folder, never into its own subtree, never onto a
 * taken name) and that DELETE /document-folders/{folderId} removes only an empty folder. The
 * delete of a folder with a document runs the real existsInFolder query, and the delete of an
 * empty folder proves that query answers false. Both endpoints answer 404 for a missing or
 * foreign folder, and 403 to a GUEST and to a member without Otak access.
 */
class DocumentFolderMoveDeleteIT extends AbstractOtakDocumentsIT {

    private static final String FOLDERS_PATH = "/document-folders";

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
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "foldermoveadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "foldermovemember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "foldermoveguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "foldermoveother");
    }

    // ---- helpers ----

    private String moveBody(UUID parentId) {
        if (parentId == null) {
            return "{\"parentId\":null}";
        }
        return "{\"parentId\":\"" + parentId + "\"}";
    }

    private String createBody(String name, UUID parentId) {
        if (parentId == null) {
            return "{\"name\":\"" + name + "\"}";
        }
        return "{\"name\":\"" + name + "\",\"parentId\":\"" + parentId + "\"}";
    }

    private UUID createFolder(Tenant owner, Person caller, String name, UUID parentId) throws Exception {
        MvcResult result = mockMvc.perform(in(owner, post(FOLDERS_PATH), caller.jwt(), createBody(name, parentId)))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(result, "$.data.id"));
    }

    private void fileDocumentInFolder(UUID folderId) throws Exception {
        String legalEntityId = createLegalEntity(tenant, admin, "Korur " + uniqueSuffix().substring(0, 6));
        String relationId = createRelation(tenant, admin, "Relation " + uniqueSuffix());
        String body = "{\"entityType\":\"RELATION\",\"entityId\":\"" + relationId + "\",\"legalEntityId\":\""
                + legalEntityId + "\",\"title\":\"Proposal\",\"type\":\"PROPOSAL\",\"language\":\"EN\"}";
        String documentId = read(mockMvc.perform(in(tenant, post("/documents"), admin.jwt(), body))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        jdbcTemplate.update("UPDATE shrine.documents SET folder_id = ? WHERE id = ?::uuid", folderId, documentId);
    }

    private String storedParent(UUID folderId) {
        return jdbcTemplate.queryForObject("SELECT parent_id::text FROM shrine.document_folders WHERE id = ?",
                String.class, folderId);
    }

    private int folderRows(UUID folderId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.document_folders WHERE id = ?",
                Integer.class, folderId);
    }

    private String uniqueName(String prefix) {
        return prefix + " " + uniqueSuffix();
    }

    // ---- move ----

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

    @Test
    @DisplayName("The moved folder answers its direct document count")
    void move_answersDirectDocumentCount() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID targetId = createFolder(tenant, admin, uniqueName("Archive"), null);
        fileDocumentInFolder(folderId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(targetId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentCount").value(1));
    }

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

    // ---- delete ----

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

    @Test
    @DisplayName("A folder that holds a document answers 409 DOC_STA_004 through the document existence query")
    void delete_folderWithDocument_answers409() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        fileDocumentInFolder(folderId);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_004"));
        assertThat(folderRows(folderId)).isEqualTo(1);
    }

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

    @Test
    @DisplayName("A folder whose only document sits in a subfolder is still refused because of the subfolder")
    void delete_documentOnlyInSubfolder_answers409() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        UUID subfolderId = createFolder(tenant, admin, uniqueName("2026"), folderId);
        fileDocumentInFolder(subfolderId);

        // Act and assert
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_004"));
    }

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

    // ---- access ----

    @Test
    @DisplayName("A GUEST is refused with 403 on move and on delete")
    void guest_moveAndDelete_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), guest.jwt(), moveBody(null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), guest.jwt(), null))
                .andExpect(status().isForbidden());
        assertThat(folderRows(folderId)).isEqualTo(1);
    }

    @Test
    @DisplayName("A member without Otak access is refused with 403 and APP_SEC_001 on move and on delete")
    void memberWithoutOtakAccess_moveAndDelete_answers403() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Guarded"), null);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'OTAK'::shrine_app_grant_app_enum",
                tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, patch(FOLDERS_PATH + "/" + folderId + "/parent"), member.jwt(), moveBody(null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        mockMvc.perform(in(tenant, delete(FOLDERS_PATH + "/" + folderId), member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        assertThat(folderRows(folderId)).isEqualTo(1);
    }

    @Test
    @DisplayName("A request without a token answers 401 on move and on delete")
    void withoutToken_moveAndDelete_answers401() throws Exception {
        mockMvc.perform(patch(FOLDERS_PATH + "/" + UUID.randomUUID() + "/parent")
                .header("X-Organization-ID", tenant.id()).contentType("application/json").content(moveBody(null)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(FOLDERS_PATH + "/" + UUID.randomUUID()).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }
}
