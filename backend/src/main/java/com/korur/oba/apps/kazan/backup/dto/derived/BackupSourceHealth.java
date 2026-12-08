package com.korur.oba.apps.kazan.backup.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;

/**
 * Purpose:
 * Holds the health a check judged for a source: its status and the reason it holds.
 *
 * Bigger picture:
 * The two are judged together, so a stored status never goes without the reason a reader needs to
 * fix it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param status the status of the source
 * @param reason why the source holds the status
 */
public record BackupSourceHealth(

        // The status of the source.
        BackupSourceStatus status,

        // Why the source holds the status.
        BackupSourceStatusReason reason
) {
}
