package com.korur.oba.connect.inbox.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the inbox notification connect domain (INB).
 *
 * Numeric suffixes are append-only; never renumber an existing code, since the clients may
 * already match on it.
 */
public enum ExceptionDomainInboxError implements ExceptionDomainError {

    // ── Not Found (INB_NOT) ─────────────────────────────────────────────────
    // Also the answer for another user's or another organization's notification, so a caller cannot
    // learn which notification ids exist.
    NOT_INBOX_NOTIFICATION_FOUND("INB_NOT_001", "Inbox notification not found.", ExceptionCategory.NOT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainInboxError(String code, String message, ExceptionCategory category) {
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
