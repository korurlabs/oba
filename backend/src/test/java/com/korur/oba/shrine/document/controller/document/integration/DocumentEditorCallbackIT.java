package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.shrine.document.helper.common.DocumentFileStorage;
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.EuroOfficeFileServerStub;

/**
 * Purpose:
 * Proves the editor server's save callback through the real security chain, the database, Azurite and a
 * stand-in of the editor's file cache: a finished edit replaces the stored file with the edited one as a new
 * blob, records the last editor and deletes the old blob; an unsigned callback answers 401; a key of an
 * older version, a last editor who is not a member and a file the editor cannot give answer {"error":1} and
 * keep the stored file; a status
 * without a file is acknowledged; a body over 64 KiB is refused with 413.
 *
 * Bigger picture:
 * The callback is the only way an edit in the editor reaches the document, so a lost or wrongly applied
 * save loses a user's work.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
class DocumentEditorCallbackIT extends AbstractDocumentFolderIT {

    private static final String UPLOAD_PATH = DOCUMENTS_PATH + "/files";

    @Autowired
    private EuroOfficeJwtHelper euroOfficeJwtHelper;

    @Autowired
    private DocumentFileStorage documentFileStorage;

    private Tenant tenant;
    private Person member;
    private Person lastEditor;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "editorsave");
        lastEditor = signInAs(tenant, OrganizationMemberRole.MEMBER, "editorlast");
    }

    private String uploadFile(byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "Offerte.docx", "application/octet-stream", content);
        MvcResult created = mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(file), member.jwt(), null))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.data.id");
    }

    /**
     * The key the editor opens the document with, read from the editor config as the browser gets it.
     */
    private String currentKey(String documentId) throws Exception {
        String body = mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId + "/editor"), member.jwt(),
                        null))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.config.document.key");
    }

    private byte[] readStoredFile(String fileUrl) throws IOException {
        try (InputStream stored = documentFileStorage.openFile(fileUrl)) {
            return stored.readAllBytes();
        }
    }

    private String storedFileUrl(String documentId) {
        return jdbcTemplate.queryForObject("SELECT file_blob_url FROM shrine.documents WHERE id = ?::uuid",
                String.class, documentId);
    }

    private String callbackPath(String documentId) {
        return "/documents/integrations/euro-office/" + tenant.id() + "/" + documentId + "/callback";
    }

    private MockHttpServletRequestBuilder callback(String documentId, int status, String key, String cachePath) {
        return callbackBy(lastEditor.user().getId().toString(), documentId, status, key, cachePath);
    }

    /**
     * A callback as the editor server sends it: the callback in the token's payload claim and in the body.
     */
    private MockHttpServletRequestBuilder callbackBy(String editorId, String documentId, int status, String key,
                                                     String cachePath) {
        Map<String, Object> payload = Map.of("key", key, "status", status,
                "url", "https://otak.test/office" + cachePath + "?md5=abc&expires=1",
                "users", List.of(editorId), "filetype", "docx");
        String token = euroOfficeJwtHelper.sign(Map.of("payload", payload));
        return post(callbackPath(documentId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"key\":\"" + key + "\",\"status\":" + status + "}");
    }

    private static byte[] uniqueContent(String label) {
        return (label + " " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("A finished edit replaces the stored file, records the last editor and deletes the old blob")
    void finishedEdit_replacesTheFile() throws Exception {
        // Arrange
        String documentId = uploadFile(uniqueContent("original"));
        String key = currentKey(documentId);
        String oldFileUrl = storedFileUrl(documentId);
        byte[] edited = uniqueContent("edited version with more text");
        String cachePath = "/cache/files/" + key + "/output.docx";
        EuroOfficeFileServerStub.serve(cachePath, edited);

        // Act
        mockMvc.perform(callback(documentId, 2, key, cachePath))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"error\":0}", true));

        // Assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileSize").value(edited.length))
                .andExpect(jsonPath("$.data.fileName").value("Offerte.docx"))
                .andExpect(jsonPath("$.data.updatedBy.id").value(lastEditor.user().getId().toString()));
        String newFileUrl = storedFileUrl(documentId);
        assertThat(newFileUrl).isNotEqualTo(oldFileUrl).endsWith(".docx");
        assertThat(readStoredFile(newFileUrl)).isEqualTo(edited);
        assertThatThrownBy(() -> readStoredFile(oldFileUrl)).isInstanceOf(RuntimeException.class);
        assertThat(currentKey(documentId)).isNotEqualTo(key);
    }

    @Test
    @DisplayName("A callback without a token is refused with 401")
    void noToken_answers401() throws Exception {
        // Arrange
        String documentId = uploadFile(uniqueContent("original"));

        // Act and assert
        mockMvc.perform(post(callbackPath(documentId)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A key of an older version answers error 1 and keeps the stored file")
    void staleKey_answersErrorOneAndKeepsTheFile() throws Exception {
        // Arrange
        String documentId = uploadFile(uniqueContent("original"));
        String oldFileUrl = storedFileUrl(documentId);
        String cachePath = "/cache/files/stale/output.docx";
        EuroOfficeFileServerStub.serve(cachePath, uniqueContent("stale"));

        // Act
        mockMvc.perform(callback(documentId, 2, UUID.randomUUID().toString(), cachePath))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"error\":1}", true));

        // Assert
        assertThat(storedFileUrl(documentId)).isEqualTo(oldFileUrl);
    }

    @Test
    @DisplayName("A last editor who is not a member of the organization answers error 1 and changes nothing")
    void editorNotMember_answersErrorOneAndKeepsTheFile() throws Exception {
        // Arrange
        byte[] original = uniqueContent("original");
        String documentId = uploadFile(original);
        String key = currentKey(documentId);
        String oldFileUrl = storedFileUrl(documentId);
        String cachePath = "/cache/files/" + key + "/output.docx";
        EuroOfficeFileServerStub.serve(cachePath, uniqueContent("edited by an outsider"));

        // Act
        mockMvc.perform(callbackBy(UUID.randomUUID().toString(), documentId, 2, key, cachePath))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"error\":1}", true));

        // Assert
        assertThat(storedFileUrl(documentId)).isEqualTo(oldFileUrl);
        assertThat(readStoredFile(oldFileUrl)).isEqualTo(original);
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileSize").value(original.length))
                .andExpect(jsonPath("$.data.updatedBy.id").value(member.user().getId().toString()));
    }

    @Test
    @DisplayName("A file the editor server cannot give answers error 1 and keeps the stored file")
    void fetchFails_answersErrorOneAndKeepsTheFile() throws Exception {
        // Arrange
        byte[] original = uniqueContent("original");
        String documentId = uploadFile(original);
        String key = currentKey(documentId);
        String oldFileUrl = storedFileUrl(documentId);

        // Act
        mockMvc.perform(callback(documentId, 2, key, "/cache/files/" + key + "/missing.docx"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"error\":1}", true));

        // Assert
        assertThat(storedFileUrl(documentId)).isEqualTo(oldFileUrl);
        assertThat(readStoredFile(oldFileUrl)).isEqualTo(original);
    }

    @Test
    @DisplayName("A session closed without changes is acknowledged and changes nothing")
    void closedUnchanged_isAcknowledged() throws Exception {
        // Arrange
        String documentId = uploadFile(uniqueContent("original"));
        String key = currentKey(documentId);
        String oldFileUrl = storedFileUrl(documentId);

        // Act
        mockMvc.perform(callback(documentId, 4, key, "/cache/files/" + key + "/output.docx"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"error\":0}", true));

        // Assert
        assertThat(storedFileUrl(documentId)).isEqualTo(oldFileUrl);
    }

    @Test
    @DisplayName("A callback body over 64 KiB is refused with 413 GEN_API_008")
    void bodyOverTheLimit_answers413() throws Exception {
        // Arrange
        String documentId = uploadFile(uniqueContent("original"));
        String key = currentKey(documentId);
        byte[] body = new byte[64 * 1024 + 1];

        // Act and assert
        mockMvc.perform(callback(documentId, 2, key, "/cache/files/" + key + "/output.docx").content(body))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error.code").value("GEN_API_008"));
        assertThat(storedFileUrl(documentId)).isNotNull();
    }
}
