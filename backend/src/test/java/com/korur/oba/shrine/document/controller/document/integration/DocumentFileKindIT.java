package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.service.AzureBlobStorageService;
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves, through the real security chain, the database and the blob store, what a FILE document
 * answers: its kind and file fields in the list and the detail, a download URL that names the
 * original file, DOC_VAL_007 for the actions only an HTML document has, filing and deleting with
 * its stored file, and the organization's Otak access instead of an owner check.
 *
 * Bigger picture:
 * FILE documents come from the library import and have no owner, legal entity, type or language.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
class DocumentFileKindIT extends AbstractDocumentFolderIT {

    private static final String FILE_NAME = "Offerte Fabrikam.docx";

    @MockitoSpyBean
    private AzureBlobStorageService azureBlobStorageService;

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person otherAdmin;

    /**
     * Purpose:
     * Builds two organizations, an admin and a member in the first and an admin in the second.
     *
     * Bigger picture:
     * The second organization proves that a FILE document stays within its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a sign-in fails
     */
    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "fileadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "filemember");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "fileother");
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
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param folderId the folder to file it in, or null for the root
     * @return the id of the document
     */
    private String insertFileDocument(UUID folderId) {
        byte[] content = ("file " + uniqueSuffix()).getBytes(StandardCharsets.UTF_8);
        String blobUrl = azureBlobStorageService.uploadFile(UUID.randomUUID() + ".docx", content);
        UUID editorId = admin.user().getId();
        return jdbcTemplate.queryForObject("INSERT INTO shrine.documents (organization_id, folder_id, title, kind, "
                + "file_blob_url, file_name, content_type, file_size, source_item_id, source_modified_at, "
                + "source_modified_by, created_by_id, updated_by_id) VALUES (?, ?, ?, 'FILE'::shrine_document_kind_enum, "
                + "?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id::text", String.class, tenant.organization().getId(),
                folderId, FILE_NAME, blobUrl, FILE_NAME,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", (long) content.length,
                "item-" + uniqueSuffix(), Timestamp.from(Instant.parse("2025-03-02T14:10:00Z")), "Jan de Vries",
                editorId, editorId);
    }

    /**
     * Purpose:
     * Reads one column of a document as text.
     *
     * Bigger picture:
     * Lets a test check what the database holds after a request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param documentId the document
     * @param column     the column
     * @return the value as text
     */
    private String documentColumn(String documentId, String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + "::text FROM shrine.documents WHERE id = ?::uuid",
                String.class, documentId);
    }

    /**
     * Purpose:
     * Proves that the list of a folder shows a FILE document with its kind and file fields.
     *
     * Bigger picture:
     * The library shows imported files next to designed documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("The list shows a FILE document with its kind, name, size and source, without owner fields")
    void list_showsTheFileDocumentWithItsFileFields() throws Exception {
        // Arrange
        UUID folderId = insertFolder(tenant, null, uniqueName("Sales"), admin);
        String documentId = insertFileDocument(folderId);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH).param("folderId", folderId.toString()), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(documentId))
                .andExpect(jsonPath("$.data[0].kind").value("FILE"))
                .andExpect(jsonPath("$.data[0].fileName").value(FILE_NAME))
                .andExpect(jsonPath("$.data[0].fileSize").isNumber())
                .andExpect(jsonPath("$.data[0].sourceModifiedAt").value("2025-03-02T14:10:00Z"))
                .andExpect(jsonPath("$.data[0].sourceModifiedBy").value("Jan de Vries"))
                .andExpect(jsonPath("$.data[0].entityId").doesNotExist())
                .andExpect(jsonPath("$.data[0].legalEntityShortName").doesNotExist());
    }

    /**
     * Purpose:
     * Proves that the detail of a FILE document carries a signed URL that downloads it under its name.
     *
     * Bigger picture:
     * The blob is named after a UUID; the user must get the original file name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("The detail of a FILE document carries a signed URL that downloads it under its original name")
    void detail_signsAFileUrlWithTheOriginalName() throws Exception {
        // Arrange
        String documentId = insertFileDocument(null);

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("FILE"))
                .andExpect(jsonPath("$.data.fileUrl").value(containsString("sig=")))
                .andExpect(jsonPath("$.data.fileUrl").value(containsString("Offerte%2520Fabrikam.docx")))
                .andExpect(jsonPath("$.data.htmlUrl").doesNotExist())
                .andExpect(jsonPath("$.data.legalEntityId").doesNotExist());
    }

    /**
     * Purpose:
     * Proves that editing, replacing the files of and attaching a FILE document each answer 422 DOC_VAL_007.
     *
     * Bigger picture:
     * Those actions need the fields, HTML and PDF that only an HTML document has.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Editing, replacing files of and attaching a FILE document answer 422 DOC_VAL_007")
    void htmlOnlyActions_answer422DocVal007AndChangeNothing() throws Exception {
        // Arrange
        String documentId = insertFileDocument(null);
        String path = DOCUMENTS_PATH + "/" + documentId;
        String legalEntityId = createLegalEntity(tenant, admin, "Korur " + uniqueSuffix().substring(0, 6));
        MockMultipartFile html = new MockMultipartFile("html", "a.html", "text/html", "<p>Hi</p>".getBytes());
        MockMultipartFile pdf = new MockMultipartFile("pdf", "a.pdf", "application/pdf",
                "%PDF-1.4 x".getBytes(StandardCharsets.UTF_8));

        // Act and assert
        mockMvc.perform(in(tenant, put(path), member.jwt(), "{\"title\":\"NDA\",\"type\":\"NDA\",\"language\":\"NL\","
                        + "\"legalEntityId\":\"" + legalEntityId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_007"));
        mockMvc.perform(in(tenant, multipart(HttpMethod.PUT, path + "/files").file(html).file(pdf), member.jwt(),
                        null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_007"));
        mockMvc.perform(in(tenant, post(path + "/attachments"), admin.jwt(),
                        "{\"entityType\":\"MAIL\",\"entityId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("DOC_VAL_007"));
        assertThat(documentColumn(documentId, "title")).isEqualTo(FILE_NAME);
        assertThat(documentColumn(documentId, "html_blob_url")).isNull();
    }

    /**
     * Purpose:
     * Proves that a member files a FILE document in a folder.
     *
     * Bigger picture:
     * Imported files are sorted like any other document.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A member files a FILE document in a folder")
    void assignFolder_filesTheFileDocument() throws Exception {
        // Arrange
        String documentId = insertFileDocument(null);
        UUID folderId = insertFolder(tenant, null, uniqueName("Archive"), admin);

        // Act and assert
        mockMvc.perform(in(tenant, patch(DOCUMENTS_PATH + "/" + documentId + "/folder"), member.jwt(),
                        "{\"folderId\":\"" + folderId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.folderId").value(folderId.toString()));
        assertThat(documentColumn(documentId, "folder_id")).isEqualTo(folderId.toString());
    }

    /**
     * Purpose:
     * Proves that deleting a FILE document removes the row and then its stored file.
     *
     * Bigger picture:
     * A deleted document must not leave its file behind in the blob store.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Deleting a FILE document removes the row and its stored file")
    void delete_removesTheRowAndTheStoredFile() throws Exception {
        // Arrange
        String documentId = insertFileDocument(null);
        String blobUrl = documentColumn(documentId, "file_blob_url");

        // Act
        mockMvc.perform(in(tenant, delete(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isOk());

        // Assert
        assertThat(count("SELECT count(*) FROM shrine.documents WHERE id = ?::uuid", documentId)).isZero();
        verify(azureBlobStorageService).deleteFile(blobUrl);
    }

    /**
     * Purpose:
     * Proves that a member without Otak access is refused a FILE document.
     *
     * Bigger picture:
     * A FILE document has no owner, so the organization's Otak access guards it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A member without Otak access is refused a FILE document with 403")
    void memberWithoutOtakAccess_isRefused() throws Exception {
        // Arrange
        String documentId = insertFileDocument(null);
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                + "AND app = 'OTAK'::shrine_app_grant_app_enum", tenant.organization().getId());

        // Act and assert
        mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        mockMvc.perform(in(tenant, delete(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isForbidden());
        assertThat(count("SELECT count(*) FROM shrine.documents WHERE id = ?::uuid", documentId)).isEqualTo(1L);
    }

    /**
     * Purpose:
     * Proves that another organization gets 404 DOC_NOT_002 for a FILE document.
     *
     * Bigger picture:
     * A document id reveals nothing to another tenant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("Another organization gets 404 DOC_NOT_002 for a FILE document")
    void documentOfAnotherOrganization_answers404DocNot002() throws Exception {
        // Arrange
        String documentId = insertFileDocument(null);

        // Act and assert
        mockMvc.perform(in(otherTenant, get(DOCUMENTS_PATH + "/" + documentId), otherAdmin.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_002"));
    }
}
