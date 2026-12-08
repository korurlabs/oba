package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * One backup instance of an Azure Backup vault: the resource it protects, the policy it follows
 * and which containers of a storage account it copies to the vault.
 *
 * A backup instance is the link between a vault and one protected resource. A vault that protects
 * three storage accounts has three instances, and Kazan creates one backup source per instance.
 *
 * Example:
 * The vault contoso-backup-vault protects the storage account contosodocs. Azure answers, and this
 * record keeps:
 *
 * - backupInstanceId: /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/contoso-backup-vault/backupInstances/contosodocs-contosodocs-00000000-0000-0000-0000-000000000001
 * - name: contosodocs-contosodocs-00000000-0000-0000-0000-000000000001
 * - datasourceType: Microsoft.Storage/storageAccounts/blobServices
 * - resourceId: /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-storage/providers/Microsoft.Storage/storageAccounts/contosodocs
 * - resourceName: contosodocs
 * - policyId: .../backupVaults/contoso-backup-vault/backupPolicies/daily-blob-policy
 * - protectionConfigured: true (Azure's protectionStatus.status is ProtectionConfigured)
 * - protectedContainers: [invoices, contracts]
 * - autoProtectContainers: false
 * - excludedContainerPrefixes: []
 *
 * With auto-protection the same account could instead read autoProtectContainers true,
 * protectedContainers [] and excludedContainerPrefixes [tmp], meaning every container is copied
 * except those whose name starts with tmp, including containers created later.
 *
 * Bigger picture:
 * The resource id points at a storage account, a different resource type from the vault, often in
 * another resource group. Kazan reads that account separately for its own recovery settings
 * (point-in-time restore, versioning, soft delete), which protect the data only while the account
 * exists; this instance describes the off-site copy kept in the vault.
 *
 * @see "Backup Instances - List, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-instances/list?view=rest-dataprotection-2026-07-01"
 * @see "Backup Instances - Get, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-instances/get?view=rest-dataprotection-2026-07-01"
 * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 *
 * @param backupInstanceId          the full resource id of the instance, as Azure writes it
 * @param name                      the instance's name
 * @param datasourceType            what is backed up, such as
 *                                  Microsoft.Storage/storageAccounts/blobServices (see
 *                                  AzureResourceManagerConstant.STORAGE_BLOB_DATASOURCE_TYPE)
 * @param resourceId                the resource id of the protected resource, such as the storage
 *                                  account
 * @param resourceName              the name of the protected resource, such as the storage
 *                                  account's name
 * @param policyId                  the resource id of the policy the instance follows, null when
 *                                  Azure names none
 * @param protectionConfigured      true while the copies to the vault run as the policy says
 *                                  (protectionStatus ProtectionConfigured)
 * @param protectedContainers       the containers copied to the vault by name; empty with
 *                                  auto-protection
 * @param autoProtectContainers     true when every container is copied, also one created later
 * @param excludedContainerPrefixes with auto-protection, the name prefixes of the containers left
 *                                  out; empty otherwise
 */
public record AzureBackupInstancePayload(
        String backupInstanceId,
        String name,
        String datasourceType,
        String resourceId,
        String resourceName,
        String policyId,
        boolean protectionConfigured,
        List<String> protectedContainers,
        boolean autoProtectContainers,
        List<String> excludedContainerPrefixes
) {
}
