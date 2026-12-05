package com.korur.oba.apps.kazan.backup.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;

/**
 * The kind of a backup run: who started the backup Azure took.
 *
 * Azure documents exactly two values for a backup's {@code backupType} (api-version
 * 2026-10-01, "Backups Automatic And On Demand - List By Server"), and each has one kind here.
 * Both kinds follow the server's backup retention; only an on-demand backup can be deleted by
 * the customer.
 */
public enum BackupRunKind {

    // Azure took the backup by itself ("Full"), as part of the server's automatic backups.
    FULL,

    // A person started the backup in the portal, the CLI or the API ("Customer On-Demand").
    ON_DEMAND;

    /**
     * The kind of the backup type Azure reports for a backup.
     *
     * @param backupType the {@code backupType} of the backup, exactly as Azure reports it
     * @return the kind, or empty when Azure reports no type or one it does not document
     */
    public static Optional<BackupRunKind> fromAzureBackupType(String backupType) {
        if (BackupRunConstant.AZURE_BACKUP_TYPE_FULL.equals(backupType)) {
            return Optional.of(FULL);
        }
        if (BackupRunConstant.AZURE_BACKUP_TYPE_ON_DEMAND.equals(backupType)) {
            return Optional.of(ON_DEMAND);
        }
        return Optional.empty();
    }
}
