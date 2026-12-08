package com.korur.oba.apps.kazan.backup.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;

/**
 * Who started a backup run: Azure's schedule or a person.
 */
public enum BackupRunStartedBy {

    // Azure's backup schedule or policy started the run.
    SCHEDULED,

    // A person started the run on demand.
    MANUAL;

    /**
     * Who started a PostgreSQL backup, from the backup type Azure reports, case ignored:
     * "Customer On-Demand" is {@link #MANUAL}, and anything else, null included, is
     * {@link #SCHEDULED}, because Azure takes every other backup on its own schedule.
     *
     * @param backupType the backup type Azure reports, possibly null
     * @return who started the backup
     */
    public static BackupRunStartedBy fromAzureBackupType(String backupType) {
        // A backup without a type was not started by a person.
        if (backupType == null) {
            return SCHEDULED;
        }
        // Only a backup a customer started on demand counts as manual.
        if (BackupRunConstant.AZURE_BACKUP_TYPE_ON_DEMAND.equalsIgnoreCase(backupType.strip())) {
            return MANUAL;
        }
        return SCHEDULED;
    }
}
