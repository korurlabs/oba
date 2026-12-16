package com.korur.oba.shrine.document.enums.importrun;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Lifecycle of an import run: RUNNING while it works, SUCCEEDED when the walk finished (files may
 * still have failed, the report says), FAILED when the walk could not start or finish, and
 * INTERRUPTED when the application stopped while it was RUNNING.
 *
 * Bigger picture:
 * At most one run per organization is RUNNING, enforced by a partial unique index, and a rerun
 * after INTERRUPTED continues by skipping what is already imported.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
public enum DocumentImportStatus {
    RUNNING,
    SUCCEEDED,
    FAILED,
    INTERRUPTED
}
