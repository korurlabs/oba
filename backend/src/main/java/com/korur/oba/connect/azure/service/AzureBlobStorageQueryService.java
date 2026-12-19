package com.korur.oba.connect.azure.service;

// 3. Java SDK
import java.io.InputStream;
import java.util.List;

/**
 * Read/query service for Azure Blob Storage operations.
 *
 * <p>Handles download, list, and SAS URL generation operations against Azure Blob Storage.</p>
 */
public interface AzureBlobStorageQueryService {

    byte[] downloadFile(String fileName);

    byte[] downloadFile(String containerKey, String fileName);

    List<String> listFiles(String prefix);

    List<String> listFiles(String containerKey, String prefix);

    byte[] downloadPrivateBlob(String blobUrl);

    /**
     * Purpose:
     * Opens a read stream over a private blob of the default container.
     *
     * Bigger picture:
     * For files too large to hold in memory: the blob is fetched in chunks while the caller reads the
     * stream. No transaction is held while the caller reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param blobName the blob name relative to the default container root
     * @return the open stream; the caller closes it
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.IntegrationErrorException AZR_UPS_002
     *         when the blob is missing or can not be read
     */
    InputStream openPrivateBlob(String blobName);

    String generateSasUrl(String filename);

    /**
     * Generates a SAS URL for a blob in a specific container.
     *
     * @param containerKey the container key as registered in the multi-container client
     * @param blobName     the blob name relative to the container root
     * @return a full URL including the SAS token query string
     */
    String generateSasUrl(String containerKey, String blobName);

    /**
     * Purpose:
     * Generates a signed read URL of a blob in the default container that downloads under the given
     * file name.
     *
     * Bigger picture:
     * Stored files keep a UUID blob name; the signed URL gives the browser the original name back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param blobName         the blob name relative to the default container root
     * @param downloadFileName the file name the browser should use
     * @return a full URL including the SAS token query string
     */
    String generateDownloadSasUrl(String blobName, String downloadFileName);
}
