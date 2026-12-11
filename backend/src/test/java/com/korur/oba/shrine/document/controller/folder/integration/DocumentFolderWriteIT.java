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
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Proves, through the real security chain and the database, that POST /document-folders and
 * PUT /document-folders/{folderId} create and rename folders with a trimmed name that is unique
 * among its siblings with case ignored, answer 404 for a missing or foreign folder, 422 for an
 * invalid name, and 403 to a GUEST and to a member without Otak access.
 */
class DocumentFolderWriteIT extends AbstractOtakDocumentsIT {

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
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "folderwriteadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "folderwritemember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "folderwriteguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "folderwriteother");
    }

    // ---- helpers ----

    private String createBody(String name, UUID parentId) {
        if (parentId == null) {
            return "{\"name\":\"" + name + "\"}";
        }
        return "{\"name\":\"" + name + "\",\"parentId\":\"" + parentId + "\"}";
    }

    private String renameBody(String name) {
        return "{\"name\":\"" + name + "\"}";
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

    private String uniqueName(String prefix) {
        return prefix + " " + uniqueSuffix();
    }

    // ---- create ----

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

    @Test
    @DisplayName("A parent that does not exist answers 404 DOC_NOT_003")
    void createUnderMissingParent_answers404() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("Orphan", UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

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

    @Test
    @DisplayName("A blank name answers 422 GEN_VAL_001")
    void createWithBlankName_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("   ", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A name with a slash answers 422 GEN_VAL_001")
    void createWithSlash_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("a/b", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A name with a backslash answers 422 GEN_VAL_001")
    void createWithBackslash_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("a\\\\b", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A name of 101 characters answers 422 and a name of 100 characters is created")
    void createWithNameLength_limitIs100() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("x".repeat(101), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), createBody("y".repeat(100), null)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("A request without a name answers 422 GEN_VAL_001")
    void createWithoutName_answers422() throws Exception {
        mockMvc.perform(in(tenant, post(FOLDERS_PATH), admin.jwt(), "{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    // ---- rename ----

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

    @Test
    @DisplayName("The rename answer carries the direct document count of the folder")
    void rename_answersCurrentDocumentCount() throws Exception {
        // Arrange
        UUID folderId = createFolder(tenant, admin, uniqueName("Counted"), null);
        fileDocumentInFolder(folderId);
        fileDocumentInFolder(folderId);

        // Act and assert
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + folderId), admin.jwt(), renameBody(uniqueName("After"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentCount").value(2));
    }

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

    @Test
    @DisplayName("A folder that does not exist answers 404 DOC_NOT_003")
    void renameMissingFolder_answers404() throws Exception {
        mockMvc.perform(in(tenant, put(FOLDERS_PATH + "/" + UUID.randomUUID()), admin.jwt(), renameBody("Any")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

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

    // ---- access ----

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
