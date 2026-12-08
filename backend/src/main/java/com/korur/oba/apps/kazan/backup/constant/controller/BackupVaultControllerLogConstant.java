package com.korur.oba.apps.kazan.backup.constant.controller;

/**
 * Log message constants for backup vault controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupVaultControllerLogConstant {

    private BackupVaultControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String VAULT_FOLLOW_REQUEST = "Received request to follow backup vault";
    public static final String VAULT_FOLLOW_COMPLETED = "Follow backup vault request completed";
}
