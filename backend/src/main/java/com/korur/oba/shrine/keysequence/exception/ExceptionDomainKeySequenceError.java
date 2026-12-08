package com.korur.oba.shrine.keysequence.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for key sequences (KSQ), the prefix and counter behind the numbered keys of an
 * organization's items.
 *
 * Codes are namespaced by ExceptionCategory: KSQ_VAL_* for a request a field annotation can not refuse. Numeric
 * suffixes are append-only: never renumber an existing code, since clients may already match on it.
 */
public enum ExceptionDomainKeySequenceError implements ExceptionDomainError {

    // ── Validation (KSQ_VAL) ────────────────────────────────────────────────
    // One update sets each kind at most once, so the saved prefix never depends on the order of the list.
    VAL_KIND_DUPLICATE("KSQ_VAL_001", "A key kind is given more than once.", ExceptionCategory.VAL);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainKeySequenceError(String code, String message, ExceptionCategory category) {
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
