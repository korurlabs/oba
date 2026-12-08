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
    public static final String RESOURCE_DUPLICATE = "Backup source resource already followed: organizationId={}";
    public static final String NAME_DUPLICATE = "Backup source name already taken: name={}, organizationId={}";
    public static final String UNIQUE_RACE_LOST = "Backup source taken by a concurrent write: constraint={}, "
            + "organizationId={}";

    // A source delete refused because live compliance evidence still cites one of its runs.
    public static final String SOURCE_HAS_EVIDENCE = "Backup source delete refused, evidence refers to its runs: "
            + "sourceId={}, organizationId={}";

    // A check stored for a source removed while Azure was read; nothing is stored for it.
    public static final String SOURCE_NO_LONGER_FOLLOWED = "Backup source check not stored, the source is gone: "
            + "sourceId={}";
}
