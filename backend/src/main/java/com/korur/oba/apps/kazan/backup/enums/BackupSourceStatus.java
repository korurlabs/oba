package com.korur.oba.apps.kazan.backup.enums;

/**
 * How fresh the latest backup of a source is, as of its last sync.
 */
public enum BackupSourceStatus {

    // Saved, but no sync has finished yet.
    PENDING,

    // The latest backup completed within the freshness window.
    HEALTHY,

    // The last sync succeeded, but the latest backup is older than the freshness window, or there is none.
    STALE,

    // The last sync was refused or failed; the earlier fields and runs are kept.
    FAILING
}
