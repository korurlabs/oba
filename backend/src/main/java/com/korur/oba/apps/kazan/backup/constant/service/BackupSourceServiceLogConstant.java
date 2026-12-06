package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for backup source write operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceServiceLogConstant {

    private BackupSourceServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SOURCE_CREATED = "Backup source created: id={}, organizationId={}, connectionId={}, "
            + "system={}";

    // A source soft deleted with its runs; the run count shows how much history the delete hid.
    public static final String SOURCE_DELETED = "Backup source deleted: id={}, organizationId={}, deletedRuns={}";

    public static final String SYNC_RECORDED = "Backup source sync recorded: id={}, status={}, newRuns={}";
    public static final String SYNC_FAILURE_RECORDED = "Backup source sync failure recorded: id={}, errorCode={}";
    public static final String SYNC_RECORD_SKIPPED_SOURCE_GONE = "Backup source sync not recorded, the source is "
            + "gone: id={}";
}
