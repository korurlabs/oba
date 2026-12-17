package com.korur.oba.connect.azure.client.unit;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;

// 2. Third-party
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobContainerClientBuilder;
import com.azure.storage.blob.models.ParallelTransferOptions;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.azure.storage.common.StorageSharedKeyCredential;
import com.azure.storage.common.sas.SasProtocol;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureBlobStorageClient;
import com.korur.oba.connect.azure.constant.client.AzureBlobStorageClientConstant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AzureBlobStorageClient}.
 *
 * The container clients are real SDK clients with a throwaway shared key: SAS signing happens
 * locally, so no storage endpoint is contacted.
 */
class AzureBlobStorageClientUnitTest {

    private static final String ACCOUNT_NAME = "devstoreaccount1";
    private static final String CONTAINER_NAME = "dev-container";
    private static final String BLOB_NAME = "image.png";
    private static final String HTTPS_ENDPOINT = "https://" + ACCOUNT_NAME + ".blob.core.windows.net";
    private static final String HTTP_ENDPOINT = "http://127.0.0.1:10000/" + ACCOUNT_NAME;
    private static final String PDF_BLOB_NAME = "3f1c2a90-template.pdf";
    private static final String HTML_BLOB_NAME = "3f1c2a90-template.html";
    private static final String SIGNED_PROTOCOL_PARAM = "spr";
    private static final String CONTENT_TYPE_OVERRIDE_PARAM = "rsct";
    private static final String CONTENT_DISPOSITION_OVERRIDE_PARAM = "rscd";
    private static final int SAS_TTL_MINUTES = 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Nested
    class GenerateBlobSasUrl {

        @Test
        void httpsEndpoint_signsHttpsOnly() {
            // Arrange
            AzureBlobStorageClient client = new AzureBlobStorageClient(buildContainerClient(HTTPS_ENDPOINT), SAS_TTL_MINUTES);

            // Act
            String sasUrl = client.generateBlobSasUrl(BLOB_NAME);

            // Assert
            assertTrue(sasUrl.startsWith(HTTPS_ENDPOINT + "/" + CONTAINER_NAME + "/" + BLOB_NAME + "?"),
                    "The signed URL should point at the blob on the HTTPS endpoint");
            assertEquals(Optional.of(SasProtocol.HTTPS_ONLY.toString()), queryParam(sasUrl, SIGNED_PROTOCOL_PARAM),
                    "An HTTPS endpoint must only accept the token over HTTPS");
        }

        @Test
        void httpEndpoint_signsHttpsAndHttp() {
            // Arrange
            AzureBlobStorageClient client = new AzureBlobStorageClient(buildContainerClient(HTTP_ENDPOINT), SAS_TTL_MINUTES);

            // Act
            String sasUrl = client.generateBlobSasUrl(BLOB_NAME);

            // Assert
            assertTrue(sasUrl.startsWith(HTTP_ENDPOINT + "/" + CONTAINER_NAME + "/" + BLOB_NAME + "?"),
                    "The signed URL should point at the blob on the HTTP endpoint");
            assertEquals(Optional.of(SasProtocol.HTTPS_HTTP.toString()), queryParam(sasUrl, SIGNED_PROTOCOL_PARAM),
                    "A plain-HTTP endpoint such as Azurite must accept the token over HTTP");
        }

        @Test
        void pdfBlob_overridesContentTypeAndServesInline() {
            // Arrange
            AzureBlobStorageClient client = new AzureBlobStorageClient(buildContainerClient(HTTPS_ENDPOINT), SAS_TTL_MINUTES);

            // Act
            String sasUrl = client.generateBlobSasUrl(PDF_BLOB_NAME);

            // Assert
            assertEquals(Optional.of(MediaType.APPLICATION_PDF_VALUE), queryParam(sasUrl, CONTENT_TYPE_OVERRIDE_PARAM),
                    "A PDF must be served as application/pdf, even when it was stored without a content type");
            assertEquals(Optional.of(AzureBlobStorageClientConstant.CONTENT_DISPOSITION_INLINE),
                    queryParam(sasUrl, CONTENT_DISPOSITION_OVERRIDE_PARAM),
                    "A PDF must be served inline so a preview frame shows it");
        }

        @Test
        void htmlBlob_overridesContentTypeAndServesAsAttachment() {
            // Arrange
            AzureBlobStorageClient client = new AzureBlobStorageClient(buildContainerClient(HTTPS_ENDPOINT), SAS_TTL_MINUTES);

            // Act
            String sasUrl = client.generateBlobSasUrl(HTML_BLOB_NAME);

            // Assert
            assertEquals(Optional.of(MediaType.TEXT_HTML_VALUE), queryParam(sasUrl, CONTENT_TYPE_OVERRIDE_PARAM),
                    "An HTML blob must keep its own content type");
            assertEquals(Optional.of(AzureBlobStorageClientConstant.CONTENT_DISPOSITION_ATTACHMENT),
                    queryParam(sasUrl, CONTENT_DISPOSITION_OVERRIDE_PARAM),
                    "Markup must never render on the storage origin");
        }
    }

    @Nested
    class UploadFile {

        @Test
        void pdfFile_storesPdfContentType() {
            // Arrange
            BlobContainerClient containerClient = mock(BlobContainerClient.class);
            BlobClient blobClient = mock(BlobClient.class);
            when(containerClient.getBlobContainerUrl()).thenReturn(HTTPS_ENDPOINT + "/" + CONTAINER_NAME);
            when(containerClient.getBlobClient(PDF_BLOB_NAME)).thenReturn(blobClient);
            AzureBlobStorageClient client = new AzureBlobStorageClient(containerClient, SAS_TTL_MINUTES);
            byte[] content = new byte[] {1, 2, 3};
            InputStream fileData = new ByteArrayInputStream(content);

            // Act
            client.uploadFile(PDF_BLOB_NAME, fileData, content.length);

            // Assert
            ArgumentCaptor<BlobParallelUploadOptions> optionsCaptor = ArgumentCaptor.forClass(BlobParallelUploadOptions.class);
            verify(blobClient).uploadWithResponse(optionsCaptor.capture(), isNull(), eq(Context.NONE));
            BlobParallelUploadOptions options = optionsCaptor.getValue();
            assertEquals(MediaType.APPLICATION_PDF_VALUE, options.getHeaders().getContentType(),
                    "The stored blob must carry the content type of its name");
            assertNull(options.getRequestConditions(),
                    "An upload must overwrite a blob of the same name, as before");
        }

        /**
         * Purpose:
         * Proves that a stream upload carries fixed block, single-put and concurrency limits.
         *
         * Bigger picture:
         * With the SDK defaults a file of up to 256 MiB is buffered whole in heap before one put,
         * so a few concurrent large uploads would exhaust the pod's memory.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A stream upload goes up in bounded blocks instead of one buffered put")
        void anyFile_uploadsInBoundedBlocks() {
            // Arrange
            BlobContainerClient containerClient = mock(BlobContainerClient.class);
            BlobClient blobClient = mock(BlobClient.class);
            when(containerClient.getBlobContainerUrl()).thenReturn(HTTPS_ENDPOINT + "/" + CONTAINER_NAME);
            when(containerClient.getBlobClient(PDF_BLOB_NAME)).thenReturn(blobClient);
            AzureBlobStorageClient client = new AzureBlobStorageClient(containerClient, SAS_TTL_MINUTES);
            byte[] content = new byte[] {1, 2, 3};
            InputStream fileData = new ByteArrayInputStream(content);

            // Act
            client.uploadFile(PDF_BLOB_NAME, fileData, content.length);

            // Assert
            ArgumentCaptor<BlobParallelUploadOptions> optionsCaptor = ArgumentCaptor.forClass(BlobParallelUploadOptions.class);
            verify(blobClient).uploadWithResponse(optionsCaptor.capture(), isNull(), eq(Context.NONE));
            ParallelTransferOptions transferOptions = optionsCaptor.getValue().getParallelTransferOptions();
            assertEquals(AzureBlobStorageClientConstant.UPLOAD_BLOCK_SIZE_BYTES, transferOptions.getBlockSizeLong(),
                    "Each block must have the fixed block size");
            assertEquals(AzureBlobStorageClientConstant.UPLOAD_MAX_SINGLE_PUT_SIZE_BYTES,
                    transferOptions.getMaxSingleUploadSizeLong(),
                    "A file above the single-put size must go up in blocks, not be buffered whole");
            assertEquals(AzureBlobStorageClientConstant.UPLOAD_MAX_CONCURRENCY, transferOptions.getMaxConcurrency(),
                    "Only a bounded number of blocks may be in flight");
        }
    }

    @Nested
    class ResolveContentType {

        @Test
        void pdfExtension_returnsApplicationPdf() {
            // Act
            String contentType = AzureBlobStorageClient.resolveContentType(PDF_BLOB_NAME);

            // Assert
            assertEquals(MediaType.APPLICATION_PDF_VALUE, contentType);
        }

        @Test
        void upperCaseExtension_returnsMatchingType() {
            // Act
            String contentType = AzureBlobStorageClient.resolveContentType("3f1c2a90-photo.PNG");

            // Assert
            assertEquals(MediaType.IMAGE_PNG_VALUE, contentType);
        }

        @Test
        void unknownExtension_returnsOctetStream() {
            // Act
            String contentType = AzureBlobStorageClient.resolveContentType("3f1c2a90-archive.unknownext");

            // Assert
            assertEquals(MediaType.APPLICATION_OCTET_STREAM_VALUE, contentType);
        }

        @Test
        void noExtension_returnsOctetStream() {
            // Act
            String contentType = AzureBlobStorageClient.resolveContentType("3f1c2a90");

            // Assert
            assertEquals(MediaType.APPLICATION_OCTET_STREAM_VALUE, contentType);
        }
    }

    @Nested
    class ResolveContentDisposition {

        @Test
        void pdf_returnsInline() {
            assertEquals(AzureBlobStorageClientConstant.CONTENT_DISPOSITION_INLINE,
                    AzureBlobStorageClient.resolveContentDisposition(MediaType.APPLICATION_PDF_VALUE));
        }

        @Test
        void rasterImage_returnsInline() {
            assertEquals(AzureBlobStorageClientConstant.CONTENT_DISPOSITION_INLINE,
                    AzureBlobStorageClient.resolveContentDisposition(MediaType.IMAGE_JPEG_VALUE));
        }

        @Test
        void svgImage_returnsAttachment() {
            assertEquals(AzureBlobStorageClientConstant.CONTENT_DISPOSITION_ATTACHMENT,
                    AzureBlobStorageClient.resolveContentDisposition(AzureBlobStorageClientConstant.IMAGE_SVG_XML_VALUE));
        }

        @Test
        void octetStream_returnsAttachment() {
            assertEquals(AzureBlobStorageClientConstant.CONTENT_DISPOSITION_ATTACHMENT,
                    AzureBlobStorageClient.resolveContentDisposition(MediaType.APPLICATION_OCTET_STREAM_VALUE));
        }
    }

    /**
     * Purpose:
     * Groups the tests of a signed download URL that names the file.
     *
     * Bigger picture:
     * Imported files are stored under a UUID name; the user must still get the original file name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    @DisplayName("Signing a download URL with the original file name")
    class GenerateDownloadSasUrl {

        /**
         * Purpose:
         * Proves that a Word file downloads as an attachment under its original name, with the content
         * type taken from the blob name.
         *
         * Bigger picture:
         * Without the name the browser saves the file under its UUID blob name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A Word file is signed as an attachment that carries its original name")
        void wordFile_servesAsAttachmentUnderTheOriginalName() {
            // Arrange
            AzureBlobStorageClient client = new AzureBlobStorageClient(buildContainerClient(HTTPS_ENDPOINT), SAS_TTL_MINUTES);

            // Act
            String sasUrl = client.generateDownloadSasUrl("3f1c2a90.docx", "Offerte Fabrikam.docx");

            // Assert
            assertTrue(sasUrl.startsWith(HTTPS_ENDPOINT + "/" + CONTAINER_NAME + "/3f1c2a90.docx?"),
                    "The signed URL should point at the blob, not at the original name");
            assertEquals(Optional.of("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
                    queryParam(sasUrl, CONTENT_TYPE_OVERRIDE_PARAM), "The content type comes from the blob name");
            assertEquals(Optional.of("attachment; filename=\"Offerte Fabrikam.docx\"; "
                    + "filename*=UTF-8''Offerte%20Fabrikam.docx"),
                    queryParam(sasUrl, CONTENT_DISPOSITION_OVERRIDE_PARAM),
                    "A Word file is saved under its original name");
        }
    }

    /**
     * Purpose:
     * Groups the tests of the disposition that names the file.
     *
     * Bigger picture:
     * File names come from the source library and may hold spaces, quotes and non-ASCII letters.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    @DisplayName("Resolving the disposition of a named download")
    class ResolveNamedContentDisposition {

        /**
         * Purpose:
         * Proves that spaces and non-ASCII letters are percent-encoded as UTF-8, with an ASCII fallback name.
         *
         * Bigger picture:
         * A raw non-ASCII name is not valid in a header and would reach the browser garbled.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Spaces and non-ASCII letters in the name are percent-encoded as UTF-8")
        void nonAsciiNameWithSpaces_isPercentEncodedAsUtf8() {
            // Act
            String disposition = AzureBlobStorageClient.resolveContentDisposition(MediaType.APPLICATION_PDF_VALUE,
                    "Sözleşme één.pdf");

            // Assert
            assertEquals("inline; filename=\"Soezlesme een.pdf\"; "
                    + "filename*=UTF-8''S%C3%B6zle%C5%9Fme%20%C3%A9%C3%A9n.pdf", disposition);
        }

        /**
         * Purpose:
         * Proves that quotes and semicolons in a name can not add a parameter to the header: the fallback
         * name escapes the quote and the encoded name percent-encodes both.
         *
         * Bigger picture:
         * A file name is data from outside; it must never change the meaning of the header.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Quotes and semicolons in the name are encoded, so they can not add a header parameter")
        void nameWithQuoteAndSemicolon_isEncoded() {
            // Act
            String disposition = AzureBlobStorageClient.resolveContentDisposition(
                    MediaType.APPLICATION_OCTET_STREAM_VALUE, "a\";b=c.txt");

            // Assert
            assertEquals("attachment; filename=\"a\\\";b=c.txt\"; filename*=UTF-8''a%22%3Bb%3Dc.txt", disposition);
        }
    }

    private static BlobContainerClient buildContainerClient(String endpoint) {
        byte[] accountKey = new byte[64];
        RANDOM.nextBytes(accountKey);
        StorageSharedKeyCredential credential = new StorageSharedKeyCredential(
                ACCOUNT_NAME, Base64.getEncoder().encodeToString(accountKey));
        return new BlobContainerClientBuilder()
                .endpoint(endpoint)
                .containerName(CONTAINER_NAME)
                .credential(credential)
                .buildClient();
    }

    private static Optional<String> queryParam(String url, String name) {
        String query = URI.create(url).getRawQuery();
        return Arrays.stream(query.split("&"))
                .map((String pair) -> pair.split("=", 2))
                .filter((String[] pair) -> pair.length == 2 && pair[0].equals(name))
                .map((String[] pair) -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8))
                .findFirst();
    }
}
