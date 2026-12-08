package com.korur.oba.apps.kazan.backup.constant.controller;

/**
 * Log message constants for backup source controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceControllerLogConstant {

    private BackupSourceControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SOURCE_LIST_REQUEST = "Received request to list backup sources";
    public static final String SOURCE_LIST_COMPLETED = "List backup sources request completed";

    public static final String SOURCE_GET_REQUEST = "Received request to get backup source";
    public static final String SOURCE_GET_COMPLETED = "Get backup source request completed";
    public static final String SOURCE_CREATE_REQUEST = "Received request to create backup source";
    public static final String SOURCE_CREATE_COMPLETED = "Create backup source request completed";

    public static final String SOURCE_SYNC_REQUEST = "Received request to sync backup source";
    public static final String SOURCE_SYNC_COMPLETED = "Sync backup source request completed";

    public static final String SOURCE_DELETE_REQUEST = "Received request to delete backup source";
    public static final String SOURCE_DELETE_COMPLETED = "Delete backup source request completed";
}
