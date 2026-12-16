package com.korur.oba.connect.azure.client;

// 1. Framework-level
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

// 2. Third-party
import com.azure.storage.blob.BlobClient;
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobHttpHeaders;
import com.azure.storage.blob.models.BlobItem;
import com.azure.storage.blob.models.ParallelTransferOptions;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.azure.storage.blob.sas.BlobSasPermission;
import com.azure.storage.blob.sas.BlobServiceSasSignatureValues;
import com.azure.storage.common.sas.SasProtocol;

// 3. Java SDK
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

// 4. Internal
import com.korur.oba.connect.azure.constant.client.AzureBlobStorageClientConstant;

/**
 * Client for Azure Blob Storage operations on a single container.
 * Handles basic blob operations such as upload, download, list, and delete.
 */
public class AzureBlobStorageClient {

    private final BlobContainerClient containerClient;
    private final int sasTtlMinutes;
    private final SasProtocol sasProtocol;

    /**
     * Creates a new client for a specific blob container.
     *
     * @param containerClient The Azure BlobContainerClient
     * @param sasTtlMinutes   The SAS token time-to-live in minutes
     */
    public AzureBlobStorageClient(BlobContainerClient containerClient, int sasTtlMinutes) {
        this.containerClient = Objects.requireNonNull(containerClient, "Container client cannot be null");
        this.sasTtlMinutes = sasTtlMinutes;
        this.sasProtocol = resolveSasProtocol(containerClient.getBlobContainerUrl());
    }

    /**
     * Uploads a file to Azure Blob Storage, replacing a blob of the same name.
     *
     * A blob stored without a content type is served as application/octet-stream, so a browser
     * saves a PDF instead of showing it. The content type is therefore resolved from the file name
     * ({@link #resolveContentType}) and stored on the blob, and storage serves a PDF as
     * application/pdf.
     *
     * The SDK's default transfer options buffer up to 256 MiB in heap before one single put, so a
     * large file would be held whole. Fixed block and single-put sizes with a small concurrency
     * send the stream in blocks instead, and memory stays bounded by block size times concurrency.
     *
     * @param fileName The name of the file to be uploaded
     * @param fileData An InputStream containing the file data
     * @param fileSize The size of the file in bytes
     * @return The URL of the uploaded blob
     */
    public String uploadFile(String fileName, InputStream fileData, long fileSize) {
        Objects.requireNonNull(fileName, "File name cannot be null");
        Objects.requireNonNull(fileData, "File data cannot be null");

        BlobClient blobClient = containerClient.getBlobClient(fileName);
        BlobHttpHeaders headers = new BlobHttpHeaders().setContentType(resolveContentType(fileName));
        ParallelTransferOptions transferOptions = new ParallelTransferOptions()
                .setBlockSizeLong(AzureBlobStorageClientConstant.UPLOAD_BLOCK_SIZE_BYTES)
                .setMaxSingleUploadSizeLong(AzureBlobStorageClientConstant.UPLOAD_MAX_SINGLE_PUT_SIZE_BYTES)
                .setMaxConcurrency(AzureBlobStorageClientConstant.UPLOAD_MAX_CONCURRENCY);
        BlobParallelUploadOptions uploadOptions = new BlobParallelUploadOptions(fileData, fileSize)
                .setHeaders(headers)
                .setParallelTransferOptions(transferOptions);
        // The short upload(data, size, true) cannot take headers, so the content type needs the
        // longer form with upload options. It sets no request conditions, so it still overwrites
        // a blob of the same name, as the short form's overwrite flag did.
        blobClient.uploadWithResponse(uploadOptions, null, Context.NONE);
        return blobClient.getBlobUrl();
    }

    /**
     * Downloads a file from Azure Blob Storage.
     *
     * @param fileName The name of the file to be downloaded
     * @return A byte array containing the downloaded file content
     */
    public byte[] downloadFile(String fileName) {
        Objects.requireNonNull(fileName, "File name cannot be null");

        BlobClient blobClient = containerClient.getBlobClient(fileName);
        return blobClient.downloadContent().toBytes();
    }

    /**
     * Lists all files in Azure Blob Storage with a specific prefix.
     *
     * @param prefix The prefix to filter files
     * @return A list of file URLs matching the prefix
     */
    public List<String> listFiles(String prefix) {
        Objects.requireNonNull(prefix, "Prefix cannot be null");

        List<String> fileUrls = new ArrayList<>();
        for (BlobItem blobItem : containerClient.listBlobsByHierarchy(prefix)) {
            fileUrls.add(containerClient.getBlobClient(blobItem.getName()).getBlobUrl());
        }
        return fileUrls;
    }

    /**
     * Deletes a file from Azure Blob Storage.
     *
     * @param fileUrl The URL of the file to be deleted
     */
    public void deleteFile(String fileUrl) {
        Objects.requireNonNull(fileUrl, "File URL cannot be null");

        String blobName = fileUrl.substring(fileUrl.lastIndexOf("/") + 1);
        BlobClient blobClient = containerClient.getBlobClient(blobName);
        blobClient.delete();
    }

    /**
     * Generates a full URL to the specified blob with an appended Shared Access Signature (SAS) token.
     *
     * The returned URL enables secure access to the blob for clients (e.g., frontend applications)
     * without exposing Azure Storage account credentials. The SAS token is appended as query parameters
     * using a '?' separator, which is required by standard URL syntax to distinguish the base
     * URL path from the query string.
     *
     * The token is restricted to HTTPS when the container is served over HTTPS. A plain-HTTP endpoint,
     * such as the local Azurite emulator, rejects an HTTPS-only token, so there the token allows both.
     *
     * The token also overrides the response headers: the content type comes from the blob name, and
     * only a PDF or a raster image is served inline. Blobs stored before uploads carried a content type
     * are served as an octet stream otherwise, which a browser saves instead of showing in a preview.
     * Every other type is served as an attachment, so a signed link never renders markup such as HTML
     * or SVG on the storage origin.
     *
     * Example return format:
     * https://<account>.blob.core.windows.net/<container>/<blob>?sv=...&sig=...
     *
     * @param fileName The name of the blob inside this container
     * @return The full blob URL including the SAS token as query parameters
     */
    public String generateBlobSasUrl(String fileName) {
        String contentType = resolveContentType(fileName);
        return signBlob(fileName, contentType, resolveContentDisposition(contentType));
    }

    /**
     * Purpose:
     * Generates a signed read URL of a blob that a browser saves or opens under the given file name.
     *
     * Bigger picture:
     * Blob names are a UUID with the original extension, so a plain signed URL downloads a file named
     * after the UUID. The token here carries the same content type and inline or attachment choice as
     * {@link #generateBlobSasUrl(String)}, plus the original file name in the Content-Disposition.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param blobName         the name of the blob inside this container
     * @param downloadFileName the file name the browser should use, such as the original name of an imported file
     * @return the full blob URL including the SAS token as query parameters
     */
    public String generateDownloadSasUrl(String blobName, String downloadFileName) {
        String contentType = resolveContentType(blobName);
        return signBlob(blobName, contentType, resolveContentDisposition(contentType, downloadFileName));
    }

    /**
     * Purpose:
     * Signs a read-only URL of a blob that overrides the content type and disposition it is served with.
     *
     * Bigger picture:
     * The token starts a minute in the past against clock skew and ends after the configured TTL.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param blobName           the name of the blob inside this container
     * @param contentType        the content type the response carries
     * @param contentDisposition the Content-Disposition the response carries
     * @return the full blob URL including the SAS token as query parameters
     */
    private String signBlob(String blobName, String contentType, String contentDisposition) {
        // Create permissions - By default allow reading always.
        BlobSasPermission permissions = new BlobSasPermission()
                .setReadPermission(true).setWritePermission(false);

        // Set expiry time using the configured TTL.
        OffsetDateTime expiryTime = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(sasTtlMinutes);

        // Build the SAS values - with time zone scew
        BlobServiceSasSignatureValues sasValues = new BlobServiceSasSignatureValues(expiryTime, permissions)
                .setStartTime(OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1))
                .setProtocol(sasProtocol)
                .setContentType(contentType)
                .setContentDisposition(contentDisposition);

        BlobClient blobClient = containerClient.getBlobClient(blobName);

        // Generate the SAS token
        String sasToken = blobClient.generateSas(sasValues);

        // Return the full URL with SAS
        return blobClient.getBlobUrl() + "?" + sasToken;
    }

    public BlobContainerClient getContainerClient() {
        return containerClient;
    }

    /**
     * Resolves the content type of a blob from the extension of its name.
     *
     * @param fileName The blob name, such as a UUID followed by the original file extension
     * @return The matching content type, or application/octet-stream for an unknown or missing extension
     */
    public static String resolveContentType(String fileName) {
        Objects.requireNonNull(fileName, "File name cannot be null");

        MediaType mediaType = MediaTypeFactory.getMediaType(fileName)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        return mediaType.toString();
    }

    /**
     * Resolves the Content-Disposition a signed URL serves a blob with.
     *
     * A PDF or a raster image is shown inline, so a preview frame or a new tab displays it. SVG is
     * excluded because it can carry script, and every other type is served as an attachment.
     *
     * @param contentType The content type of the blob, as returned by {@link #resolveContentType}
     * @return {@link AzureBlobStorageClientConstant#CONTENT_DISPOSITION_INLINE} for a PDF or a raster
     *         image, otherwise {@link AzureBlobStorageClientConstant#CONTENT_DISPOSITION_ATTACHMENT}
     */
    public static String resolveContentDisposition(String contentType) {
        MediaType mediaType = MediaType.parseMediaType(contentType);
        boolean isPdf = MediaType.APPLICATION_PDF.equalsTypeAndSubtype(mediaType);
        boolean isRasterImage = AzureBlobStorageClientConstant.IMAGE_TYPE.equals(mediaType.getType())
                && !MediaType.parseMediaType(AzureBlobStorageClientConstant.IMAGE_SVG_XML_VALUE)
                        .equalsTypeAndSubtype(mediaType);
        return isPdf || isRasterImage
                ? AzureBlobStorageClientConstant.CONTENT_DISPOSITION_INLINE
                : AzureBlobStorageClientConstant.CONTENT_DISPOSITION_ATTACHMENT;
    }

    /**
     * Purpose:
     * Resolves the Content-Disposition of a signed download that names the file.
     *
     * Bigger picture:
     * The inline or attachment choice is that of {@link #resolveContentDisposition(String)}. The name is
     * written as an RFC 5987 filename* parameter in UTF-8, so spaces, quotes and non-ASCII letters reach
     * the browser intact and can not break out of the header value, and as a quoted ASCII filename for
     * a client that does not read filename*.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param contentType      the content type of the blob, as returned by {@link #resolveContentType}
     * @param downloadFileName the file name the browser should use
     * @return the disposition type followed by the encoded file name
     */
    public static String resolveContentDisposition(String contentType, String downloadFileName) {
        return ContentDisposition.builder(resolveContentDisposition(contentType))
                .filename(downloadFileName, StandardCharsets.UTF_8)
                .build()
                .toString();
    }

    /**
     * Chooses the SAS protocol that the container endpoint can honour.
     *
     * An HTTPS endpoint keeps tokens HTTPS-only so a signed URL is never usable in clear text.
     * Any other endpoint can only be reached over HTTP, where an HTTPS-only token fails with
     * AuthorizationProtocolMismatch, so it gets a token valid for both protocols.
     *
     * @param containerUrl The URL of the blob container
     * @return {@link SasProtocol#HTTPS_ONLY} for an HTTPS endpoint, otherwise {@link SasProtocol#HTTPS_HTTP}
     */
    private static SasProtocol resolveSasProtocol(String containerUrl) {
        boolean isHttpsEndpoint = containerUrl.toLowerCase(Locale.ROOT)
                .startsWith(AzureBlobStorageClientConstant.HTTPS_URL_PREFIX);
        return isHttpsEndpoint ? SasProtocol.HTTPS_ONLY : SasProtocol.HTTPS_HTTP;
    }
}
