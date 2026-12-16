package com.korur.oba.connect.azure.service;

// 1. Framework-level
import org.springframework.core.io.InputStreamSource;

/**
 * Write service for Azure Blob Storage operations.
 *
 * <p>Handles upload and delete operations against Azure Blob Storage.</p>
 */
public interface AzureBlobStorageService {

    String uploadFile(String fileName, byte[] fileContent);

    String uploadFile(String containerKey, String fileName, byte[] fileContent);

    /**
     * Purpose:
     * Streams a file into the default container, for files too large to hold in memory.
     *
     * Bigger picture:
     * The source is opened anew for each attempt, so a retry sends the file from its start.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    String uploadFile(String fileName, InputStreamSource source, long fileSize);

    void deleteFile(String fileUrl);

    void deleteFile(String containerKey, String fileUrl);
}
