package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Everything one check of a storage account backed up by an Azure Backup vault reads, through one
 * connection in one call of {@link
 * com.korur.oba.connect.azure.service.AzureResourceManagerQueryService}.
 *
 * The answer comes from two different Azure resource types. The backup instance, the policy and
 * the jobs are read from the vault (Microsoft.DataProtection); the recovery settings and the
 * container names are read from the storage account itself (Microsoft.Storage).
 *
 * Example:
 * A check of the storage account contosodocs, protected by the vault contoso-backup-vault, reads:
 *
 * - instance: the backup instance of contosodocs, which copies the containers invoices and
 *   contracts to the vault ({@link AzureBackupInstancePayload})
 * - policy: a copy every day at 04:00 UTC, each copy kept 90 days ({@link AzureBackupPolicyPayload})
 * - blobService: point-in-time restore 7 days, versioning on, blob soft delete 14 days, container
 *   soft delete 7 days
 * - containerNames: [contracts, invoices]
 * - jobs: last night's copy with status Completed, not started by hand ({@link AzureBackupJobPayload})
 *
 * The policy and the jobs describe the vault copy: off-site, kept in the vault, and still there
 * when the account is deleted. The blob service describes the account's built-in recovery: point-in-time
 * restore, versioning and soft delete, which live inside the account and go with it.
 *
 * Bigger picture:
 * The application layer turns this into one backup source with its containers and runs. The five
 * reads go through the same connection, and a read that finds nothing refuses the whole check, so
 * a source is never stored from half an answer.
 *
 * @see "Backup Instances - Get, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-instances/get?view=rest-dataprotection-2026-07-01"
 * @see "Backup Policies - Get, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-policies/get?view=rest-dataprotection-2026-07-01"
 * @see "Jobs - List, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/jobs/list?view=rest-dataprotection-2026-07-01"
 * @see "Blob Services - Get Service Properties, api-version 2026-09-01: https://learn.microsoft.com/en-us/rest/api/storagerp/blob-services/get-service-properties?view=rest-storagerp-2026-09-01"
 * @see "Blob Containers - List, api-version 2026-09-01: https://learn.microsoft.com/en-us/rest/api/storagerp/blob-containers/list?view=rest-storagerp-2026-09-01"
 * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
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
