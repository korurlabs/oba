package com.korur.oba.shrine.document.controller.document.integration;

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
 * Proves, through the real security chain and the database, that documents sit in folders: the
 * list filters by folderId (direct contents only) and rootOnly, refuses both together with 422,
 * and answers 404 for a folder of another organization; and a document is created in a folder.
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
}
