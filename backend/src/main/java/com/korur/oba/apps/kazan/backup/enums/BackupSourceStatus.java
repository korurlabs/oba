package com.korur.oba.apps.kazan.backup.enums;

/**
 * Whether a source is backed up well enough, as of its last check. The reason the status holds is
 * a {@link BackupSourceStatusReason}.
 */
public enum BackupSourceStatus {

    // Saved, but no check has finished yet.
    PENDING,

    // A backup finished recently and every protection the source has is on.
    HEALTHY,

    // A backup exists, but the last run failed, the last success is too old, a protection layer is
    // off or a container is not covered.
    NEEDS_ATTENTION,

    // The check succeeded, but no backup has finished yet.
    NO_BACKUPS,

    // The last check was refused or failed; the earlier fields and runs are kept.
    FAILING
}
