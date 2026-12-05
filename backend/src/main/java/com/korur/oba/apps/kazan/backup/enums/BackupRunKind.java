package com.korur.oba.apps.kazan.backup.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;

/**
 * The kind of one backup, from the backup type Azure reports.
 */
public enum BackupRunKind {

    // A scheduled full backup ("Full").
    FULL,

    // A backup a person started ("Customer On-Demand").
    ON_DEMAND,

    // Any other type Azure reports, or none.
    OTHER;

    /**
     * The kind of an Azure backup type, case ignored: "Full" is {@link #FULL},
     * "Customer On-Demand" is {@link #ON_DEMAND}, and anything else, null included,
     * is {@link #OTHER}.
     *
     * @param backupType the backup type Azure reports, possibly null
     * @return the kind
     */
    public static BackupRunKind fromAzureBackupType(String backupType) {
        if (backupType == null) {
            return OTHER;
        }
        String type = backupType.strip();
        if (BackupRunConstant.AZURE_BACKUP_TYPE_FULL.equalsIgnoreCase(type)) {
            return FULL;
        }
        if (BackupRunConstant.AZURE_BACKUP_TYPE_ON_DEMAND.equalsIgnoreCase(type)) {
            return ON_DEMAND;
        }
        return OTHER;
    }
}
