package com.korur.oba.connect.azure.constant.service;

/**
 * Log message constants for the reads of Azure connections.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureConnectionQueryServiceLogConstant {

    private AzureConnectionQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    // A vault id an admin entered, checked against the connection before the vault is followed.
    public static final String BACKUP_VAULT_CHECKING =
            "Backup vault id checking: organizationId={}, connectionId={}";
    public static final String BACKUP_VAULT_CHECKED =
            "Backup vault id checked: organizationId={}, connectionId={}, vault={}";
}
