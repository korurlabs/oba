package com.korur.oba.apps.kazan.backup.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the backup sources of Kazan (BKP).
 *
 * The Azure refusals of a sync keep their own AZR codes, which a source stores as its last error.
 * Numeric suffixes are append-only; never renumber an existing code, since a client may already
 * match on it.
 */
public enum ExceptionDomainBackupError implements ExceptionDomainError {

    // ── Not Found (BKP_NOT) ─────────────────────────────────────────────────
    NOT_BACKUP_SOURCE_FOUND("BKP_NOT_001", "Backup source not found.", ExceptionCategory.NOT),

    // ── State (BKP_STA) ─────────────────────────────────────────────────────
    STA_BACKUP_CONNECTION_NOT_CONNECTED("BKP_STA_001",
            "The Azure connection is not connected in this organization. Verify it first.", ExceptionCategory.STA),
    STA_BACKUP_SUBSCRIPTION_NOT_LISTED("BKP_STA_002",
            "The Azure connection cannot read the subscription of this resource. Give its identity the Reader "
                    + "role and verify the connection.", ExceptionCategory.STA),
    STA_BACKUP_SOURCE_RESOURCE_DUPLICATE("BKP_STA_003",
            "This organization already follows the backups of this resource.", ExceptionCategory.STA),
    STA_BACKUP_SOURCE_NAME_DUPLICATE("BKP_STA_004",
            "This organization already has a backup source with this name.", ExceptionCategory.STA),

    // ── Validation (BKP_VAL) ────────────────────────────────────────────────
    VAL_BACKUP_SOURCE_RESOURCE_ID_INVALID("BKP_VAL_001",
            "Enter the resource id of an Azure Database for PostgreSQL flexible server.", ExceptionCategory.VAL);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainBackupError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
