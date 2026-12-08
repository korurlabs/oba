package com.korur.oba.apps.kazan.backup.enums;

/**
 * Where a backup run stands. A run in progress takes Azure's later state at the next check; a
 * finished run never changes, so a run cited as evidence keeps what it showed.
 */
public enum BackupRunStatus {

    // Azure is still copying, or the job is paused or being cancelled.
    IN_PROGRESS,

    // The copy finished, with or without warnings.
    COMPLETED,

    // The copy failed or was cancelled.
    FAILED
}
