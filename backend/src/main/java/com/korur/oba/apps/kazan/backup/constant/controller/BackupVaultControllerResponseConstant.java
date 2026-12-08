package com.korur.oba.apps.kazan.backup.constant.controller;

/**
 * Response message constants for backup vault controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupVaultControllerResponseConstant {

    private BackupVaultControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_VAULT_FOLLOWED = "Backup vault followed successfully";
    public static final String RESPONSE_VAULT_ALREADY_FOLLOWED = "Backup vault already followed, checked again";
}
