package com.korur.oba.apps.kazan.backup.constant;

/**
 * Log message constants for backup vault exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupVaultExceptionLogConstant {

    private BackupVaultExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    // A vault no longer followed, because its last live source was removed while a discovery or an add ran.
    public static final String VAULT_NOT_FOUND = "Backup vault not followed: vaultId={}";
}
