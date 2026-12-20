package com.korur.oba.connect.apple.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Apple connect domain (APL).
 *
 * The not found and state codes answer the administrator's requests on the organization's one
 * connection. The API codes answer an administrator who uploaded a key or certificate Ulak cannot use, so the
 * upload can be fixed, and a Mac whose ACME request is too large to be checked. The internal codes mark a stored or generated credential that no longer
 * reads, which only a server fault explains. No code names the value, and the log line before each
 * refusal names which credential was read.
 */
public enum ExceptionDomainAppleError implements ExceptionDomainError {

    // ── Not found (APL_NOT) ─────────────────────────────────────────────────
    NOT_APPLE_CONNECTION_FOUND("APL_NOT_001", "Apple connection not found.", ExceptionCategory.NOT),
    NOT_APPLE_ACME_ORDER_FOUND("APL_NOT_002", "ACME order not found.", ExceptionCategory.NOT),

    // ── State (APL_STA) ─────────────────────────────────────────────────────
    STA_APPLE_CONNECTION_EXISTS("APL_STA_001",
            "This organization already has an Apple connection.", ExceptionCategory.STA),
    STA_APPLE_CONNECTION_IN_USE("APL_STA_002",
            "Macs of this organization are still enrolled, so the Apple connection cannot be deleted.",
            ExceptionCategory.STA),

    // ── API (APL_API) ───────────────────────────────────────────────────────
    API_APPLE_PRIVATE_KEY_UNREADABLE("APL_API_001",
            "The private key could not be read. Upload an unencrypted PEM in PKCS#8, PKCS#1 or SEC1, raw or base64.",
            ExceptionCategory.API),
    API_APPLE_CERTIFICATE_UNREADABLE("APL_API_002",
            "The certificate could not be read. Upload an X.509 certificate PEM, raw or base64.",
            ExceptionCategory.API),
    API_APPLE_KEY_ALGORITHM_UNSUPPORTED("APL_API_003",
            "The private key is neither an RSA nor an EC key.", ExceptionCategory.API),
    API_APPLE_KEY_CERTIFICATE_MISMATCH("APL_API_004",
            "The private key does not belong to the certificate.", ExceptionCategory.API),
    API_APPLE_ACME_BODY_TOO_LARGE("APL_API_008",
            "The ACME request body is larger than the limit.", ExceptionCategory.API),
    API_APPLE_ACME_PAYLOAD_MALFORMED("APL_API_009",
            "The ACME request payload could not be read.", ExceptionCategory.API),
    API_APPLE_ACME_ACCOUNT_MISSING("APL_API_010",
            "No ACME account exists for this key.", ExceptionCategory.API),
    API_APPLE_ACME_IDENTIFIER_REJECTED("APL_API_011",
            "The order must name one permanent-identifier with a live ClientIdentifier.", ExceptionCategory.API),
    API_APPLE_ACME_ATTESTATION_REFUSED("APL_API_012",
            "The device attestation does not verify for this order.", ExceptionCategory.API),
    API_APPLE_ACME_ORDER_EXPIRED("APL_API_013", "The ACME order has expired.", ExceptionCategory.API),

    // ── Internal (APL_INT) ──────────────────────────────────────────────────
    INT_APPLE_STORED_CREDENTIAL_UNREADABLE("APL_INT_001",
            "A stored Apple credential could not be read.", ExceptionCategory.INT),
    INT_APPLE_STORED_KEY_CERTIFICATE_MISMATCH("APL_INT_002",
            "A stored Apple private key does not belong to its certificate.", ExceptionCategory.INT),
    INT_APPLE_KEY_GENERATION_FAILED("APL_INT_003",
            "The key pairs of the Apple connection could not be generated.", ExceptionCategory.INT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainAppleError(String code, String message, ExceptionCategory category) {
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
