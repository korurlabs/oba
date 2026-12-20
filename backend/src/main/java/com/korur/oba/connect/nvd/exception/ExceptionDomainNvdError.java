package com.korur.oba.connect.nvd.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the NVD connect domain (NVD), all upstream: a call to NIST's National
 * Vulnerability Database that failed, or an answer the import cannot trust. A rate limit has its own
 * code because the import stops on it instead of trying the next application.
 */
public enum ExceptionDomainNvdError implements ExceptionDomainError {

    // ── Upstream (NVD_UPS) ──────────────────────────────────────────────────
    UPS_NVD_UNREACHABLE("NVD_UPS_001", "NVD could not be reached.", ExceptionCategory.UPS),
    UPS_NVD_REFUSED("NVD_UPS_002", "NVD refused the request.", ExceptionCategory.UPS),
    UPS_NVD_RATE_LIMITED("NVD_UPS_003", "NVD's rate limit was reached.", ExceptionCategory.UPS),
    UPS_NVD_ANSWER_UNREADABLE("NVD_UPS_004", "NVD's answer could not be read.", ExceptionCategory.UPS),
    UPS_NVD_CVE_MALFORMED("NVD_UPS_005", "A CVE in NVD's answer is not in the shape NVD publishes.",
            ExceptionCategory.UPS);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainNvdError(String code, String message, ExceptionCategory category) {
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
