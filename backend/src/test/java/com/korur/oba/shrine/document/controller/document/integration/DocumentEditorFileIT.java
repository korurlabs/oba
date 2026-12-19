package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.dojo.security.token.service.ApiTokenService;
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.TestJwtDecoderConfiguration;

/**
 * Purpose:
 * Proves the editor server's download of a document file through the real security chains, the
 * database and Azurite: a token signed with the shared editor secret whose payload names the path
 * streams the stored bytes; a blob missing in storage answers the storage error; no token, a wrongly signed one, one for another document, a user's
 * Keycloak JWT or an API token answer 401; a document of another organization answers 404 and a file
 * the editor does not open 422.
 *
 * Bigger picture:
 * The editor server opens a document by downloading it from this path inside the cluster, with no user
 * session, so its token is the only key to a stored file here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
class DocumentEditorFileIT extends AbstractDocumentFolderIT {

    private static final String UPLOAD_PATH = DOCUMENTS_PATH + "/files";
    private static final String WORD_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    @Autowired
    private EuroOfficeJwtHelper euroOfficeJwtHelper;

    @Autowired
    private ApiTokenService apiTokenService;

    private Tenant tenant;
    private Person member;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "editorfile");
    }

    /**
     * Uploads a file document through the API, so its blob lies in Azurite, and returns its id.
     */
    private String uploadFile(String fileName, byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, "application/octet-stream", content);
        MvcResult created = mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(file), member.jwt(), null))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.data.id");
    }

    private static String filePath(String organizationId, String documentId) {
        return "/documents/integrations/euro-office/" + organizationId + "/" + documentId + "/file";
    }

    /**
     * A download token as the editor server sends it: the download address wrapped in the payload claim.
     */
    private String editorToken(String path) {
        return euroOfficeJwtHelper.sign(Map.of("payload", Map.of("url", EURO_OFFICE_BACKEND_URL + path)));
    }

    private static MockHttpServletRequestBuilder download(String path, String bearerToken) {
        return get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
    }

    private static byte[] uniqueContent() {
        return ("Offerte " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("A token signed with the editor secret for the path streams the stored bytes with their length")
    void signedTokenForThePath_answers200WithTheStoredBytes() throws Exception {
        // Arrange
        byte[] content = uniqueContent();
        String documentId = uploadFile("Offerte.docx", content);
        String path = filePath(tenant.id(), documentId);

        // Act
        MvcResult result = mockMvc.perform(download(path, editorToken(path)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, WORD_TYPE))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, content.length))
                .andReturn();

        // Assert
        assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(content);
    }

    @Test
    @DisplayName("A download without a token is refused with 401")
    void noToken_answers401() throws Exception {
        // Arrange
        String path = filePath(tenant.id(), uploadFile("Offerte.docx", uniqueContent()));

        // Act and assert
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A token signed with another secret is refused with 401")
    void tokenOfAnotherSecret_answers401() throws Exception {
        // Arrange
        String path = filePath(tenant.id(), uploadFile("Offerte.docx", uniqueContent()));
        SignedJWT forged = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
                .claim("payload", Map.of("url", EURO_OFFICE_BACKEND_URL + path))
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build());
        forged.sign(new MACSigner("another-secret-of-at-least-32-bytes!!".getBytes(StandardCharsets.UTF_8)));

        // Act and assert
        mockMvc.perform(download(path, forged.serialize())).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A token signed for another document does not download this one")
    void tokenForAnotherDocument_answers401() throws Exception {
        // Arrange
        String path = filePath(tenant.id(), uploadFile("Offerte.docx", uniqueContent()));
        String otherPath = filePath(tenant.id(), uploadFile("Begroting.docx", uniqueContent()));

        // Act and assert
        mockMvc.perform(download(path, editorToken(otherPath))).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A user's Keycloak JWT that opens the document's detail does not open the editor download")
    void userJwt_answers401ThoughTheDetailAcceptsIt() throws Exception {
        // Arrange
        String documentId = uploadFile("Offerte.docx", uniqueContent());
        String jwt = TestJwtDecoderConfiguration.tokenOf(member.keycloakId(), member.email());
        mockMvc.perform(get(DOCUMENTS_PATH + "/" + documentId).header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .header("X-Organization-ID", tenant.id()))
                .andExpect(status().isOk());

        // Act and assert
        mockMvc.perform(download(filePath(tenant.id(), documentId), jwt).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("An API token of a member does not open the editor download")
    void apiToken_answers401() throws Exception {
        // Arrange
        String documentId = uploadFile("Offerte.docx", uniqueContent());
        UUID machineId = jdbcTemplate.queryForObject(
                "INSERT INTO kaya.machines (organization_id, user_id, machine_name) "
                        + "VALUES (?::uuid, ?, ?) RETURNING id",
                UUID.class, tenant.id(), member.user().getId(), "editor-" + uniqueSuffix());
        String token = apiTokenService.issue(ApiTokenKind.KAYA_MACHINE, machineId, member.user(),
                tenant.organization().getId()).plaintext();

        // Act and assert
        mockMvc.perform(download(filePath(tenant.id(), documentId), token).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A signed path naming the document under another organization answers 404 DOC_NOT_002")
    void documentUnderAnotherOrganization_answers404() throws Exception {
        // Arrange
        String documentId = uploadFile("Offerte.docx", uniqueContent());
        String path = filePath(newTenant().id(), documentId);

        // Act and assert
        mockMvc.perform(download(path, editorToken(path)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_002"));
    }

    @Test
    @DisplayName("A stored file the editor does not open answers 422 DOC_VAL_008")
    void fileTheEditorDoesNotOpen_answers422() throws Exception {
        // Arrange
        String path = filePath(tenant.id(), uploadFile("Contract.pdf", uniqueContent()));

        // Act and assert
        mockMvc.perform(download(path, editorToken(path)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_008"));
    }

    @Test
    @DisplayName("A document whose blob is missing in storage answers the storage error AZR_UPS_002")
    void blobMissingInStorage_answersTheStorageError() throws Exception {
        // Arrange
        String documentId = uploadFile("Offerte.docx", uniqueContent());
        jdbcTemplate.update("UPDATE shrine.documents SET file_blob_url = ? WHERE id = ?::uuid",
                "https://blob.test/documents/missing-" + UUID.randomUUID() + ".docx", documentId);
        String path = filePath(tenant.id(), documentId);

        // Act and assert
        mockMvc.perform(download(path, editorToken(path)))
                .andExpect(status().is5xxServerError())
                .andExpect(jsonPath("$.error.code").value("AZR_UPS_002"));
    }
}
