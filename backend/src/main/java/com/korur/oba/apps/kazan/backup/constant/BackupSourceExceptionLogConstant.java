package com.korur.oba.apps.kazan.backup.constant;

/**
 * Log message constants for backup source exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceExceptionLogConstant {

    private BackupSourceExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SOURCE_NOT_FOUND = "Backup source not found: sourceId={}, organizationId={}";
    public static final String CONNECTION_NOT_CONNECTED = "Azure connection not connected for a backup source: "
            + "connectionId={}, organizationId={}";
    public static final String RESOURCE_ID_INVALID = "Backup source resource id is not a PostgreSQL flexible "
            + "server: organizationId={}";
    public static final String SUBSCRIPTION_NOT_LISTED = "Subscription not listed on the Azure connection: "
            + "subscriptionId={}, connectionId={}, organizationId={}";
    public static final String RESOURCE_DUPLICATE = "Backup source resource already followed: organizationId={}";
    public static final String NAME_DUPLICATE = "Backup source name already taken: name={}, organizationId={}";
    public static final String UNIQUE_RACE_LOST = "Backup source taken by a concurrent write: constraint={}, "
            + "organizationId={}";
}
