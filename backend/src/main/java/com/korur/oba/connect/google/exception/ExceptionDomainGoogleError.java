package com.korur.oba.connect.google.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Purpose:
 * Domain-specific error codes for the Google connect domain (GGL). The message reaches the client, so it names
 * no setting; which settings are missing is only in the server log.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public enum ExceptionDomainGoogleError implements ExceptionDomainError {

    UPS_GOOGLE_NOT_CONFIGURED("GGL_UPS_001",
            "The Google connection is not configured on this server.", ExceptionCategory.UPS);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainGoogleError(String code, String message, ExceptionCategory category) {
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
