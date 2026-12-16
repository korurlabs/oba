package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.InputStreamSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureBlobStorageService;
import com.korur.oba.dojo.exception.internal.infrastructure.IntegrationErrorException;
import com.korur.oba.shrine.document.support.AbstractDocumentFolderIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves POST /documents/files through the real security chain, the database and Azurite: an upload
 * creates a FILE document that downloads byte for byte through the detail URL, a folder of another
 * organization answers 404, a declared body above the limit answers 413, a failed blob write leaves no
 * row, and a member without Otak access is refused.
 *
 * Bigger picture:
 * This endpoint is how the oba CLI moves a document library into Otak, file by file.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
class DocumentFileUploadIT extends AbstractDocumentFolderIT {

    private static final String UPLOAD_PATH = DOCUMENTS_PATH + "/files";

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
     * The second organization owns the folder that the first may not upload into.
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
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "uploadadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "uploadmember");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "uploadother");
    }

    /**
     * Purpose:
     * Builds a file part with the given name and unique content.
     *
     * Bigger picture:
     * Unique content proves the download returns this upload and no other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param fileName the name the client sends
     * @return the part
     */
    private MockMultipartFile filePart(String fileName) {
        return new MockMultipartFile("file", fileName, "text/html",
                ("Offerte " + uniqueSuffix()).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Purpose:
     * Counts the documents of the tenant's organization.
     *
     * Bigger picture:
     * A refused upload must leave the count unchanged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @return the number of documents
     */
    private long documentCount() {
        return count("SELECT count(*) FROM shrine.documents WHERE organization_id = ?", tenant.organization().getId());
    }

    /**
     * Purpose:
     * Proves that an upload into a folder creates a FILE document that downloads byte for byte.
     *
     * Bigger picture:
     * The CLI uploads each file of the library and the user later downloads it from the detail.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("An upload creates a FILE document that downloads byte for byte through the detail URL")
    void upload_createsAFileDocumentThatDownloadsIntact() throws Exception {
        // Arrange
        UUID folderId = insertFolder(tenant, null, uniqueName("Sales"), admin);
        MockMultipartFile file = filePart("C:\\docs\\Offerte Fabrikam.docx");

        // Act
        MvcResult created = mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(file)
                        .param("folderId", folderId.toString()), member.jwt(), null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("FILE"))
                .andExpect(jsonPath("$.data.title").value("Offerte Fabrikam.docx"))
                .andExpect(jsonPath("$.data.fileName").value("Offerte Fabrikam.docx"))
                .andExpect(jsonPath("$.data.folderId").value(folderId.toString()))
                .andReturn();
        String documentId = JsonPath.read(created.getResponse().getContentAsString(), "$.data.id");
        MvcResult detail = mockMvc.perform(in(tenant, get(DOCUMENTS_PATH + "/" + documentId), member.jwt(), null))
                .andExpect(status().isOk())
                .andReturn();
        String fileUrl = JsonPath.read(detail.getResponse().getContentAsString(), "$.data.fileUrl");
        HttpResponse<byte[]> download = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(fileUrl)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());

        // Assert
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.body()).isEqualTo(file.getBytes());
        assertThat(count("SELECT count(*) FROM shrine.documents WHERE id = ?::uuid AND kind = 'FILE' AND file_size = ? "
                + "AND content_type = ? AND file_blob_url LIKE '%.docx'", documentId, (long) file.getSize(),
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document")).isEqualTo(1L);
    }

    /**
     * Purpose:
     * Proves that a folder of another organization answers 404 DOC_NOT_003 and stores nothing.
     *
     * Bigger picture:
     * A file never lands in another organization's library, and a folder id reveals nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A folder of another organization answers 404 DOC_NOT_003 and stores nothing")
    void folderOfAnotherOrganization_answers404AndStoresNothing() throws Exception {
        // Arrange
        UUID foreignFolderId = insertFolder(otherTenant, null, uniqueName("Sales"), otherAdmin);

        // Act and assert
        mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(filePart("a.pdf"))
                        .param("folderId", foreignFolderId.toString()), member.jwt(), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        assertThat(documentCount()).isZero();
        verify(azureBlobStorageService, never()).uploadFile(anyString(), any(InputStreamSource.class), anyLong());
    }

    /**
     * Purpose:
     * Proves that a body declared one byte above the upload limit answers 413 GEN_API_008 unread.
     *
     * Bigger picture:
     * The declared length is changed on the mock request, so no 251 MiB body is built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A body declared above 251 MiB answers 413 GEN_API_008 and stores nothing")
    void bodyAboveTheLimit_answers413() throws Exception {
        // Arrange
        RequestPostProcessor declaresTooMuch = (MockHttpServletRequest request) -> {
            MockHttpServletRequest declared = spy(request);
            doReturn(251L * 1024 * 1024 + 1).when(declared).getContentLengthLong();
            return declared;
        };

        // Act and assert
        mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(filePart("a.pdf")).with(declaresTooMuch),
                        member.jwt(), null))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error.code").value("GEN_API_008"));
        assertThat(documentCount()).isZero();
    }

    /**
     * Purpose:
     * Proves that a failed blob write answers 500 AZR_UPS_001 and leaves no row.
     *
     * Bigger picture:
     * A document row must never point at a file that was not stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A failed blob write answers 500 AZR_UPS_001 and leaves no row")
    void blobWriteFails_leavesNoRow() throws Exception {
        // Arrange
        doThrow(new IntegrationErrorException(ExceptionDomainAzureError.UPS_AZURE_BLOB_UPLOAD))
                .when(azureBlobStorageService).uploadFile(anyString(), any(InputStreamSource.class), anyLong());

        // Act and assert
        mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(filePart("a.pdf")), member.jwt(), null))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("AZR_UPS_001"));
        assertThat(documentCount()).isZero();
    }

    /**
     * Purpose:
     * Proves that a missing file part answers 422 and a member without Otak access 403 APP_SEC_001.
     *
     * Bigger picture:
     * Access is checked before the input, and a FILE document follows the library's Otak rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws Exception when a request fails
     */
    @Test
    @DisplayName("A missing file answers 422; without Otak access the upload answers 403 APP_SEC_001")
    void missingFileAndMissingOtakAccess_areRefused() throws Exception {
        // Act and assert
        mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).param("title", "x"), member.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                + "AND app = 'OTAK'::shrine_app_grant_app_enum", tenant.organization().getId());
        mockMvc.perform(in(tenant, multipart(UPLOAD_PATH).file(filePart("a.pdf")), member.jwt(), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        assertThat(documentCount()).isZero();
    }
}
