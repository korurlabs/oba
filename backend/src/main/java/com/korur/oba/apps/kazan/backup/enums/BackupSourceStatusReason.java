package com.korur.oba.apps.kazan.backup.enums;

/**
 * Why a source holds its {@link BackupSourceStatus}, so a reader sees what to fix without opening
 * Azure.
 */
public enum BackupSourceStatusReason {

    // No check has finished yet; goes with PENDING.
    NOT_CHECKED,

    // A backup finished within the freshness window and nothing else needs attention; goes with HEALTHY.
    RECENT_BACKUP,

    // No backup has finished yet; goes with NO_BACKUPS.
    NO_BACKUPS,

    // The newest finished run failed.
    LAST_RUN_FAILED,

    // The newest successful backup is older than the freshness window.
    LAST_BACKUP_TOO_OLD,

    // A protection layer of a storage account is off: the vault copy, point-in-time restore,
    // versioning, or blob or container soft delete.
    PROTECTION_OFF,

    // A container of a storage account is not in the vault copy.
    CONTAINER_NOT_COVERED,

    // Kazan could not check Azure; goes with FAILING.
    CHECK_FAILED
}
