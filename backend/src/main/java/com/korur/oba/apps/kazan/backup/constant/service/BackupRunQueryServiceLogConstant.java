package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for the reads of the backup runs.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupRunQueryServiceLogConstant {

    private BackupRunQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUNS_LISTING = "Backup runs listing: organizationId={}, sourceId={}";
    public static final String RUNS_LISTED = "Backup runs listed: organizationId={}, pageSize={}, total={}";
}
