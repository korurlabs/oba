package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One backup instance of an Azure Backup vault: the resource it protects, the policy it follows
 * and which containers of a storage account it copies to the vault.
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
