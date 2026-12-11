package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
 * Proves, through the real security chain and the database, that documents sit in folders: the
 * list filters by folderId (direct contents only) and rootOnly, refuses both together with 422,
 * and answers 404 for a folder of another organization; a document is created in a folder; and
 * PATCH /documents/{documentId}/folder files a document in a folder or at the root, answers 404
 * for a foreign folder or document, and 403 to a GUEST and to a member without Otak access.
 */
class DocumentFolderAssignIT extends AbstractOtakDocumentsIT {

    private static final String DOCUMENTS_PATH = "/documents";
    private static final String FOLDERS_PATH = "/document-folders";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person guest;
    private Person otherAdmin;
    private String legalEntityId;
    private String relationId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "docfolderadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "docfoldermember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "docfolderguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "docfolderother");
        legalEntityId = createLegalEntity(tenant, admin, "Korur " + uniqueSuffix().substring(0, 6));
        relationId = createRelation(tenant, admin, "Relation " + uniqueSuffix());
    }

    // ---- helpers ----

    private String documentBody(String folderId) {
        String folderPart = "";
        if (folderId != null) {
            folderPart = ",\"folderId\":\"" + folderId + "\"";
        }
        return "{\"entityType\":\"RELATION\",\"entityId\":\"" + relationId + "\",\"legalEntityId\":\""
                + legalEntityId + "\",\"title\":\"Proposal Fabrikam\",\"type\":\"PROPOSAL\",\"language\":\"EN\""
                + folderPart + "}";
    }

    private String assignBody(String folderId) {
        if (folderId == null) {
            return "{\"folderId\":null}";
        }
        return "{\"folderId\":\"" + folderId + "\"}";
    }

    private String createFolder(Tenant owner, Person caller, String name, String parentId) throws Exception {
        String body = "{\"name\":\"" + name + "\"}";
        if (parentId != null) {
            body = "{\"name\":\"" + name + "\",\"parentId\":\"" + parentId + "\"}";
        }
        MvcResult result = mockMvc.perform(in(owner, post(FOLDERS_PATH), caller.jwt(), body))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    private String createDocument(String folderId) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(folderId)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    private String storedFolderId(String documentId) {
        return jdbcTemplate.queryForObject("SELECT folder_id::text FROM shrine.documents WHERE id = ?::uuid",
                String.class, documentId);
    }

    private String uniqueName(String prefix) {
        return prefix + " " + uniqueSuffix();
    }

    // ---- list filter ----

    @Test
    @DisplayName("The list with folderId returns only the documents filed directly in that folder")
    void list_withFolderId_returnsOnlyItsDirectDocuments() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        String subfolderId = createFolder(tenant, admin, uniqueName("2026"), folderId);
        String inFolder = createDocument(folderId);
        createDocument(subfolderId);
        createDocument(null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", folderId), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(inFolder))
                .andExpect(jsonPath("$.data[0].folderId").value(folderId));
    }

    @Test
    @DisplayName("The list with rootOnly=true returns only the documents outside every folder")
    void list_withRootOnly_returnsOnlyRootDocuments() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        createDocument(folderId);
        String atRoot = createDocument(null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("rootOnly", "true"), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(atRoot))
                .andExpect(jsonPath("$.data[0].folderId").doesNotExist());
    }

    @Test
    @DisplayName("The list without a folder filter, or with rootOnly=false, returns every document")
    void list_withoutFolderFilter_returnsEveryDocument() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        createDocument(folderId);
        createDocument(null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("rootOnly", "false"), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    @DisplayName("folderId together with rootOnly=true answers 422 GEN_VAL_001")
    void list_withFolderIdAndRootOnly_answers422() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", folderId).param("rootOnly", "true"),
                member.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A folderId of another organization answers 404 DOC_NOT_003, not an empty page")
    void list_withFolderOfAnotherOrganization_answers404() throws Exception {
        // Arrange
        String foreignFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", foreignFolderId), member.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

    @Test
    @DisplayName("A folderId that does not exist answers 404 DOC_NOT_003")
    void list_withUnknownFolder_answers404() throws Exception {
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", UUID.randomUUID().toString()),
                member.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

    @Test
    @DisplayName("A GUEST listing with a folderId gets 403, not a hint whether the folder exists")
    void list_withFolderIdAsGuest_answers403() throws Exception {
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", UUID.randomUUID().toString()),
                guest.jwt(), null))
                .andExpect(status().isForbidden());
    }

    // ---- create ----

    @Test
    @DisplayName("A document created with a folderId is filed there and the answer names the folder")
    void create_withFolderId_filesTheDocument() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);

        // Act
        MvcResult result = mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(folderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.folderId").value(folderId))
                .andReturn();

        // Assert
        assertThat(storedFolderId(read(result, "$.data.id"))).isEqualTo(folderId);
    }

    @Test
    @DisplayName("A document created without a folderId sits at the root")
    void create_withoutFolderId_isAtTheRoot() throws Exception {
        // Act
        MvcResult result = mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.folderId").doesNotExist())
                .andReturn();

        // Assert
        assertThat(storedFolderId(read(result, "$.data.id"))).isNull();
    }

    @Test
    @DisplayName("Creating in a folder of another organization answers 404 DOC_NOT_003 and stores no document")
    void create_withFolderOfAnotherOrganization_answers404AndStoresNothing() throws Exception {
        // Arrange
        String foreignFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(foreignFolderId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.documents WHERE organization_id = ?",
                Integer.class, tenant.organization().getId());
        assertThat(count).isZero();
    }

    // ---- PATCH /documents/{id}/folder ----

    @Test
    @DisplayName("PATCH files a root document in a folder and records the caller as last editor")
    void assign_toFolder_answers200AndStoresIt() throws Exception {
        // Arrange
        String documentId = createDocument(null);
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), member.jwt(),
                assignBody(folderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Document filed in folder successfully"))
                .andExpect(jsonPath("$.data.id").value(documentId))
                .andExpect(jsonPath("$.data.folderId").value(folderId))
                .andExpect(jsonPath("$.data.updatedBy.id").value(member.user().getId().toString()));
        assertThat(storedFolderId(documentId)).isEqualTo(folderId);
    }

    @Test
    @DisplayName("PATCH with a null folderId moves the document back to the root")
    void assign_toRoot_clearsTheFolder() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        String documentId = createDocument(folderId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), admin.jwt(),
                assignBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.folderId").doesNotExist());
        assertThat(storedFolderId(documentId)).isNull();
    }

    @Test
    @DisplayName("PATCH moves a document from one folder to another, and the list follows")
    void assign_toAnotherFolder_movesIt() throws Exception {
        // Arrange
        String firstId = createFolder(tenant, admin, uniqueName("First"), null);
        String secondId = createFolder(tenant, admin, uniqueName("Second"), null);
        String documentId = createDocument(firstId);

        // Act
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), admin.jwt(),
                assignBody(secondId))).andExpect(status().isOk());

        // Assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", firstId), admin.jwt(), null))
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", secondId), admin.jwt(), null))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(documentId));
    }

    @Test
    @DisplayName("PATCH to the folder it is already in answers 200")
    void assign_toTheSameFolder_answers200() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);
        String documentId = createDocument(folderId);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), admin.jwt(),
                assignBody(folderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.folderId").value(folderId));
    }

    @Test
    @DisplayName("PATCH with a folder of another organization answers 404 DOC_NOT_003 and the document stays")
    void assign_toFolderOfAnotherOrganization_answers404() throws Exception {
        // Arrange
        String documentId = createDocument(null);
        String foreignFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), admin.jwt(),
                assignBody(foreignFolderId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        assertThat(storedFolderId(documentId)).isNull();
    }

    @Test
    @DisplayName("PATCH with a folder that does not exist answers 404 DOC_NOT_003")
    void assign_toUnknownFolder_answers404() throws Exception {
        // Arrange
        String documentId = createDocument(null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), admin.jwt(),
                assignBody(UUID.randomUUID().toString())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
    }

    @Test
    @DisplayName("PATCH on a document of another organization answers 404 DOC_NOT_002")
    void assign_documentOfAnotherOrganization_answers404() throws Exception {
        // Arrange
        String documentId = createDocument(null);
        String ownFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Own"), null);

        // Act and assert
        mockMvc.perform(in(otherTenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), otherAdmin.jwt(),
                assignBody(ownFolderId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_002"));
        assertThat(storedFolderId(documentId)).isNull();
    }

    @Test
    @DisplayName("PATCH on an unknown document answers 404 DOC_NOT_002")
    void assign_unknownDocument_answers404() throws Exception {
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + UUID.randomUUID() + "/folder"), admin.jwt(),
                assignBody(null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_002"));
    }

    @Test
    @DisplayName("A GUEST is refused with 403 and the document stays")
    void assign_asGuest_answers403() throws Exception {
        // Arrange
        String documentId = createDocument(null);
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), guest.jwt(),
                assignBody(folderId)))
                .andExpect(status().isForbidden());
        assertThat(storedFolderId(documentId)).isNull();
    }

    @Test
    @DisplayName("A member without Otak access is refused with 403 APP_SEC_001")
    void assign_withoutOtakAccess_answers403() throws Exception {
        // Arrange
        String documentId = createDocument(null);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'OTAK'::shrine_app_grant_app_enum",
                tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), member.jwt(),
                assignBody(null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
    }

    @Test
    @DisplayName("A request without a token answers 401")
    void assign_withoutToken_answers401() throws Exception {
        mockMvc.perform(patch(DOCUMENTS_PATH + "/" + UUID.randomUUID() + "/folder")
                .header("X-Organization-ID", tenant.id())
                .contentType("application/json").content(assignBody(null)))
                .andExpect(status().isUnauthorized());
    }
}
