package com.korur.oba.apps.kazan.backup.constant.controller;

/**
 * Log message constants for backup run controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupRunControllerLogConstant {

    private BackupRunControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUN_LIST_REQUEST = "Received request to list backup runs";
    public static final String RUN_LIST_COMPLETED = "List backup runs request completed";
}
