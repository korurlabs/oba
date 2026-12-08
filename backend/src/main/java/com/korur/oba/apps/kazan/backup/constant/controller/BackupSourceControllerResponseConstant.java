package com.korur.oba.apps.kazan.backup.constant.controller;

/**
 * Response message constants for backup source controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceControllerResponseConstant {

    private BackupSourceControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_SOURCE_LIST_RETRIEVED = "Backup sources retrieved successfully";
    public static final String RESPONSE_SOURCE_RETRIEVED = "Backup source retrieved successfully";
    public static final String RESPONSE_SOURCE_CREATED = "Backup source created successfully";
    public static final String RESPONSE_SOURCE_SYNCED = "Backup source synced";
    public static final String RESPONSE_SOURCE_DELETED = "Backup source deleted successfully";
}
