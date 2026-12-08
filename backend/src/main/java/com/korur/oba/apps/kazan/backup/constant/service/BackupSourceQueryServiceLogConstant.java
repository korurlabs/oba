package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for the reads of the backup sources.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceQueryServiceLogConstant {

    private BackupSourceQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SOURCES_LISTING = "Backup sources listing: organizationId={}";
    public static final String SOURCES_LISTED = "Backup sources listed: organizationId={}, sources={}";
    public static final String SOURCE_DETAIL_READING = "Backup source detail reading: id={}, organizationId={}";
    public static final String SOURCE_DETAIL_READ = "Backup source detail read: id={}, organizationId={}, "
            + "containers={}";
    public static final String SOURCE_NAMES_BY_ASSET_LISTING = "Backup source names by asset listing: assetId={}, "
            + "organizationId={}";
    public static final String SOURCE_NAMES_BY_ASSET_LISTED = "Backup source names by asset listed: assetId={}, "
            + "organizationId={}, sources={}";
    public static final String VAULT_IDS_LISTING = "Backup vault ids listing";
    public static final String VAULT_IDS_LISTED = "Backup vault ids listed: vaults={}";
}
