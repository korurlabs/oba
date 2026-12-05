package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for the sync of a backup source with Azure.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceSyncServiceLogConstant {

    private BackupSourceSyncServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SYNC_STARTED = "Backup source sync started: id={}";
    public static final String SYNC_SUCCEEDED = "Backup source sync succeeded: id={}, backups={}";
    public static final String SYNC_FAILED = "Backup source sync refused by Azure: id={}, errorCode={}";
    public static final String FIRST_SYNC_FAILED = "First sync of a new backup source failed, the source stays "
            + "PENDING: id={}, organizationId={}";
    public static final String SYNC_SKIPPED_SOURCE_GONE = "Backup source sync skipped, the source is gone: id={}";
}
