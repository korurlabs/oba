package com.korur.oba.apps.kazan.backup.constant.scheduler;

/**
 * Log message constants for the hourly discovery of the backup vaults and sync of the backup sources.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceSyncSchedulerLogConstant {

    private BackupSourceSyncSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SYNC_RUN_STARTED = "Hourly backup sync started";
    public static final String SYNC_RUN_COMPLETED = "Hourly backup sync completed: vaults={}, failedVaults={}, "
            + "sources={}, failedSources={}";
    public static final String SYNC_VAULT_FAILED = "Hourly backup vault discovery failed: vaultId={}";
    public static final String SYNC_SOURCE_FAILED = "Hourly backup source sync failed: sourceId={}";
}
