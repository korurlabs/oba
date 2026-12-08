package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Everything one check of a storage account backed up by an Azure Backup vault reads, through one
 * connection in one call of {@link
 * com.korur.oba.connect.azure.service.AzureResourceManagerQueryService}.
 *
 * @param instance       the backup instance that protects the storage account
 * @param policy         the policy the instance follows
 * @param blobService    the recovery settings of the storage account's blobs
 * @param containerNames the names of the account's containers, deleted ones left out
 * @param jobs           the vault's copy jobs of this instance only, in Azure's order
 */
public record AzureStorageBlobBackupPayload(
        AzureBackupInstancePayload instance,
        AzureBackupPolicyPayload policy,
        AzureBlobServicePayload blobService,
        List<String> containerNames,
        List<AzureBackupJobPayload> jobs
) {
}
