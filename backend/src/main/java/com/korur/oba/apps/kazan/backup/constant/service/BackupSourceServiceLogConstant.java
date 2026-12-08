package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for backup source write operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceServiceLogConstant {

    private BackupSourceServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    // A source create asked for, with the asset it names; a legacy request names a resource id instead, not logged.
    public static final String SOURCE_CREATING = "Backup source create requested: organizationId={}, connectionId={}, "
            + "assetId={}";

    public static final String SOURCE_CREATED = "Backup source created: id={}, organizationId={}, connectionId={}, "
            + "system={}, assetId={}";

    // A source discovery had not matched is linked by a check to the asset discovery found since.
    public static final String SOURCE_LINKED_TO_ASSET = "Backup source linked to its asset: id={}, organizationId={}, "
            + "assetId={}";

    // A source delete asked for, before the lock and the checks.
    public static final String SOURCE_DELETING = "Backup source delete requested: id={}, organizationId={}";

    // A source soft deleted with its runs; the run count shows how much history the delete hid, and the vault flag
    // whether its vault is no longer followed because this was its last live source.
    public static final String SOURCE_DELETED = "Backup source deleted: id={}, organizationId={}, deletedRuns={}, "
            + "vaultStopped={}";

    // A check of a PostgreSQL server about to be stored, with how many backups Azure listed.
    public static final String SYNC_RECORDING = "Backup source sync recording: id={}, backups={}";
    public static final String SYNC_RECORDED = "Backup source sync recorded: id={}, status={}, reason={}, newRuns={}";

    // A check of a storage account about to be stored, with how many backup jobs Azure listed for it.
    public static final String STORAGE_BLOB_SYNC_RECORDING = "Storage blob sync recording: id={}, jobs={}";
    public static final String STORAGE_BLOB_SYNC_RECORDED = "Storage blob sync recorded: id={}, status={}, reason={}, "
            + "newRuns={}, refreshedRuns={}, containers={}";

    // A refused check about to be stored, with the error code shown on the source.
    public static final String SYNC_FAILURE_RECORDING = "Backup source sync failure recording: id={}, errorCode={}";
    public static final String SYNC_FAILURE_RECORDED = "Backup source sync failure recorded: id={}, errorCode={}";
}
