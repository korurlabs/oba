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
    public static final String NAME_DUPLICATE = "Backup source name already taken: name={}, organizationId={}";
    public static final String UNIQUE_RACE_LOST = "Backup source taken by a concurrent write: constraint={}, "
            + "organizationId={}";

    // A source delete refused because live compliance evidence still cites one of its runs.
    public static final String SOURCE_HAS_EVIDENCE = "Backup source delete refused, evidence refers to its runs: "
            + "sourceId={}, organizationId={}";

    // A check stored for a source removed while Azure was read; nothing is stored for it.
    public static final String SOURCE_NO_LONGER_FOLLOWED = "Backup source check not stored, the source is gone: "
            + "sourceId={}";

    // A source create refused because its asset is unknown, of another organization, retired or of another kind.
    public static final String ASSET_NOT_FOLLOWABLE = "Backup source asset not followable: assetId={}, "
            + "organizationId={}, system={}";

    // A source create refused because a live source already reads the asset.
    public static final String ASSET_DUPLICATE = "Backup source asset already followed: assetId={}, organizationId={}";

    // A check refused because the asset of the source holds no readable Azure resource id.
    public static final String ASSET_RESOURCE_ID_UNREADABLE = "Backup source asset id not readable: sourceId={}, "
            + "assetId={}";
}
