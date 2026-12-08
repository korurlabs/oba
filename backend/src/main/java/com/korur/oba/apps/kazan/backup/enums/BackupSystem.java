package com.korur.oba.apps.kazan.backup.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;

/**
 * Purpose:
 * The kind of system a backup source is, which decides how its backups are read. It is a fixed list
 * and holds no data: the source is the one real resource (the server contoso-postgres, the storage
 * account contosodocs), and many sources share one system.
 *
 * Bigger picture:
 * The two kinds are read differently because Azure backs them up differently. A PostgreSQL flexible
 * server backs itself up, so Kazan asks the server. A storage account needs an Azure Backup vault to
 * make its off-site copy, so Kazan reads the vault; see
 * {@link com.korur.oba.apps.kazan.backup.entity.BackupVault} for the full story. A value is named
 * after the protected resource as Azure names it, never after the vault or service that backs it
 * up, so a second way of backing up the same resource keeps the same value. Each value names the
 * type of compliance asset its resource is discovered as, since a source is read through that asset
 * and the compliance domain stays unaware of backups.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
public enum BackupSystem {

    // An Azure Database for PostgreSQL Flexible Server, read through an Azure connection.
    AZURE_POSTGRESQL_FLEXIBLE(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER),

    /**
     * Purpose:
     * The blob service of an Azure storage account, backed up as a blob backup instance of an
     * Azure Backup vault and read through an Azure connection.
     *
     * Example:
     * The storage account contosodocs is protected by the vault contoso-backup-vault. Its source has
     * this system, its resource id is
     * /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-storage/providers/Microsoft.Storage/storageAccounts/contosodocs,
     * and Azure reports its backup instance with the datasource type
     * Microsoft.Storage/storageAccounts/blobServices. The vault itself
     * (Microsoft.DataProtection/backupVaults/contoso-backup-vault) is never a source of this
     * system: a vault that protects three storage accounts gives three sources.
     *
     * Bigger picture:
     * The name follows the protected resource and mirrors that datasource type. It covers only the
     * vault copy and the account's own recovery settings (point-in-time restore, versioning, soft
     * delete); Azure file shares, backed up through Recovery Services vaults, would be a value of
     * their own.
     *
     * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
     */
    AZURE_STORAGE_BLOB(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT);

    // The type of compliance asset the protected resource is discovered as.
    private final ComplianceAssetResourceType assetResourceType;

    // Fixes the asset type a source of this system is read through.
    BackupSystem(ComplianceAssetResourceType assetResourceType) {
        this.assetResourceType = assetResourceType;
    }

    public ComplianceAssetResourceType getAssetResourceType() {
        return assetResourceType;
    }
}
