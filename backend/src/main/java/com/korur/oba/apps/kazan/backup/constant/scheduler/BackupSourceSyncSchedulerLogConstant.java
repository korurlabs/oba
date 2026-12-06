package com.korur.oba.apps.kazan.backup.constant.scheduler;

/**
 * Log message constants for the hourly sync of the backup sources.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceSyncSchedulerLogConstant {

    private BackupSourceSyncSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SYNC_RUN_STARTED = "Hourly backup source sync started: sources={}";
    public static final String SYNC_RUN_COMPLETED = "Hourly backup source sync completed: sources={}, failed={}";
    public static final String SYNC_SOURCE_FAILED = "Hourly backup source sync failed: sourceId={}";
}
