package com.korur.oba.connect.eurooffice.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Euro Office connect domain (EUO).
 *
 * These codes cover the integration's own state: a missing or too short configuration, and a token that
 * could not be signed.
 */
public enum ExceptionDomainEuroOfficeError implements ExceptionDomainError {

    INT_EURO_OFFICE_NOT_CONFIGURED("EUO_INT_001",
            "The Euro Office integration is not configured.", ExceptionCategory.INT),
    INT_EURO_OFFICE_TOKEN_NOT_SIGNED("EUO_INT_002",
            "The Euro Office token could not be signed.", ExceptionCategory.INT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainEuroOfficeError(String code, String message, ExceptionCategory category) {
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
