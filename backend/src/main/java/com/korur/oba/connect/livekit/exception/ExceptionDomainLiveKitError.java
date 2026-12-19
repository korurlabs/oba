package com.korur.oba.connect.livekit.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the LiveKit connect domain (LVK).
 */
public enum ExceptionDomainLiveKitError implements ExceptionDomainError {

    UPS_LIVEKIT_UNAVAILABLE("LVK_UPS_001",
            "The voice server could not be reached. Try again later.", ExceptionCategory.UPS),

    INT_LIVEKIT_NOT_CONFIGURED("LVK_INT_001",
            "The LiveKit integration is not configured.", ExceptionCategory.INT),
    INT_LIVEKIT_TOKEN_NOT_SIGNED("LVK_INT_002",
            "The LiveKit token could not be signed.", ExceptionCategory.INT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainLiveKitError(String code, String message, ExceptionCategory category) {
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
