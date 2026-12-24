package com.korur.oba.shrine.mention.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the mention domain (MEN).
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum ExceptionDomainMentionError implements ExceptionDomainError {

    // ── Not Found (MEN_NOT) ─────────────────────────────────────────────────
    NOT_MENTION_TARGET_FOUND("MEN_NOT_001", "Mention target not found.", ExceptionCategory.NOT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainMentionError(String code, String message, ExceptionCategory category) {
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
