package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.service.AzureBlobStorageService;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves, through the real security chain, the database and the blob store, what
 * GET /documents/{documentId}/editor answers: a config signed with the editor secret for EDIT and VIEW,
 * 403 without Otak access, 404 for another organization's document, 422 for a file or document the editor
 * cannot open and 409 when the editor is not configured.
 *
 * Bigger picture:
 * The config is the only thing that lets a browser open a library file in the Euro Office editor, so its
 * access rule, signature and refusals are tested against the booted application.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
class DocumentEditorIT extends AbstractDocumentFolderIT {

    private static final String FILE_NAME = "Offerte Fabrikam.docx";

    @Autowired
    private AzureBlobStorageService azureBlobStorageService;

    @Autowired
    private EuroOfficeProperties euroOfficeProperties;

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person otherAdmin;
    private String savedJwtSecret;

    /**
     * Purpose:
     * Builds two organizations, an admin and a member in the first and an admin in the second.
     *
     * Bigger picture:
     * The second organization proves that the editor config stays within its own organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a sign-in fails
     */
    @BeforeEach
    void setUp() throws Exception {
        savedJwtSecret = euroOfficeProperties.getJwtSecret();
        tenant = newTenant();
        otherTenant = newTenant();
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "editoradmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "editormember");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "editorother");
    }

    /**
     * Purpose:
     * Puts the editor secret back after a test that removed it.
     *
     * Bigger picture:
     * All integration tests share one Spring context, so the shared setting must be whole again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @AfterEach
    void restoreSecret() {
        euroOfficeProperties.setJwtSecret(savedJwtSecret);
    }

    /**
     * Purpose:
     * Stores a file in the blob store and inserts a FILE document for it, as the import does.
     *
     * Bigger picture:
     * The import itself is not part of these tests; the row has the shape the import writes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param fileName the original file name, whose extension decides the editor type
     * @return the id of the document
     */
    private String insertFileDocument(String fileName) {
        byte[] content = ("file " + uniqueSuffix()).getBytes(StandardCharsets.UTF_8);
        String blobUrl = azureBlobStorageService.uploadFile(UUID.randomUUID() + ".bin", content);
        UUID editorId = admin.user().getId();
        return jdbcTemplate.queryForObject("INSERT INTO shrine.documents (organization_id, title, kind, "
                + "file_blob_url, file_name, content_type, file_size, source_item_id, source_modified_at, "
                + "source_modified_by, created_by_id, updated_by_id) VALUES (?, ?, 'FILE'::shrine_document_kind_enum, "
                + "?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id::text", String.class, tenant.organization().getId(),
                fileName, blobUrl, fileName, "application/octet-stream", (long) content.length,
                "item-" + uniqueSuffix(), Timestamp.from(Instant.parse("2025-03-02T14:10:00Z")), "Jan de Vries",
                editorId, editorId);
    }

    /**
     * Purpose:
     * Reads the config of a response and checks that its token was signed with the configured secret.
     *
     * Bigger picture:
     * The editor server refuses any config that does not carry Oba's signature over all of it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param token the compact token of the config
     * @return the claims of the token
     * @throws Exception when the token cannot be parsed
     */
    private Map<String, Object> verifiedClaims(String token) throws Exception {
        SignedJWT signedToken = SignedJWT.parse(token);
        assertThat(signedToken.verify(new MACVerifier(EURO_OFFICE_JWT_SECRET.getBytes(StandardCharsets.UTF_8))))
                .isTrue();
        return signedToken.getJWTClaimsSet().getClaims();
    }

    /**
     * Purpose:
     * Proves that a member who may open Otak gets a signed config that lets the editor edit the file.
     *
     * Bigger picture:
     * The editor receives the file address, the caller as user and a signature over the whole config.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Editing a .docx gets 200, the editor address and a config signed with the secret that allows edit")
    void edit_returnsTheSignedConfigWithEditPermission() throws Exception {
        // Arrange
        String documentId = insertFileDocument(FILE_NAME);

        // Act
        String body = mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), member.jwt(),
                        null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentServerUrl").value("https://otak.test/office"))
                .andExpect(jsonPath("$.data.config.documentType").value("word"))
                .andExpect(jsonPath("$.data.config.document.fileType").value("docx"))
                .andExpect(jsonPath("$.data.config.document.title").value(FILE_NAME))
                .andExpect(jsonPath("$.data.config.document.permissions.edit").value(true))
                .andExpect(jsonPath("$.data.config.document.url").value(EURO_OFFICE_BACKEND_URL
                        + "/documents/integrations/euro-office/" + tenant.organization().getId() + "/" + documentId
                        + "/file"))
                .andExpect(jsonPath("$.data.config.editorConfig.mode").value("edit"))
                .andExpect(jsonPath("$.data.config.editorConfig.user.id").value(member.user().getId().toString()))
                .andReturn().getResponse().getContentAsString();

        // Assert
        String token = JsonPath.read(body, "$.data.config.token");
        Map<String, Object> claims = verifiedClaims(token);
        assertThat(claims).containsKeys("document", "documentType", "editorConfig");
        assertThat(claims).doesNotContainKey("token");
    }

    /**
     * Purpose:
     * Proves that mode=VIEW answers a config that only reads the file.
     *
     * Bigger picture:
     * A viewer opens the same file without the right to change it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Viewing a .xlsx gets 200 and a signed config that does not allow edit")
    void view_returnsTheSignedConfigWithoutEditPermission() throws Exception {
        // Arrange
        String documentId = insertFileDocument("Cijfers.xlsx");

        // Act
        String body = mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor")
                        .param("mode", "VIEW"), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.config.documentType").value("cell"))
                .andExpect(jsonPath("$.data.config.document.fileType").value("xlsx"))
                .andExpect(jsonPath("$.data.config.document.permissions.edit").value(false))
                .andExpect(jsonPath("$.data.config.editorConfig.mode").value("view"))
                .andReturn().getResponse().getContentAsString();

        // Assert
        String token = JsonPath.read(body, "$.data.config.token");
        Map<String, Object> claims = verifiedClaims(token);
        assertThat(claims).containsKeys("document", "documentType", "editorConfig");
    }

    /**
     * Purpose:
     * Proves that a member without Otak access is refused the config in both modes.
     *
     * Bigger picture:
     * The organization's Otak access guards the library, so it guards its editor too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A member without Otak access is refused with 403 in EDIT and VIEW mode")
    void memberWithoutOtakAccess_isRefusedInBothModes() throws Exception {
        // Arrange
        String documentId = insertFileDocument(FILE_NAME);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                + "AND app = 'OTAK'::shrine_app_grant_app_enum", tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor").param("mode", "VIEW"),
                        member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
    }

    /**
     * Purpose:
     * Proves that another organization gets 404 DOC_NOT_002 and learns nothing about the file.
     *
     * Bigger picture:
     * A document id reveals nothing to another tenant, not even its format.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Another organization gets 404 DOC_NOT_002 for the document")
    void documentOfAnotherOrganization_answers404DocNot002() throws Exception {
        // Arrange
        String documentId = insertFileDocument(FILE_NAME);

        // Act and assert
        mockMvc.perform(in(otherTenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), otherAdmin.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_002"));
    }

    /**
     * Purpose:
     * Proves that a file that is not a Word or Excel file answers 422 DOC_VAL_008.
     *
     * Bigger picture:
     * The editor opens only .docx and .xlsx.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A .pdf FILE document answers 422 DOC_VAL_008")
    void pdfFile_answers422DocVal008() throws Exception {
        // Arrange
        String documentId = insertFileDocument("Contract.pdf");

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), member.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_008"));
    }

    /**
     * Purpose:
     * Proves that a designed HTML document answers 422 DOC_VAL_008.
     *
     * Bigger picture:
     * Only imported files open in the editor; a designed document has its own editor.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("An HTML document answers 422 DOC_VAL_008")
    void htmlDocument_answers422DocVal008() throws Exception {
        // Arrange
        String documentId = createDocumentInFolder(tenant, admin, null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), admin.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_008"));
    }

    /**
     * Purpose:
     * Proves that an editor without a usable secret answers 409 DOC_STA_005.
     *
     * Bigger picture:
     * A deployment without the editor must say so instead of signing a config with no secret.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Without the editor's secret the config answers 409 DOC_STA_005")
    void editorNotConfigured_answers409DocSta005() throws Exception {
        // Arrange
        String documentId = insertFileDocument(FILE_NAME);
        euroOfficeProperties.setJwtSecret(null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), member.jwt(), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOC_STA_005"));
    }
}
