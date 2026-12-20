package com.korur.oba.connect.apple.constant.validator;

/**
 * Log message constants for the JWS check of signed ACME requests. They name the connection, the path
 * and the refusal reason, never a payload, key or nonce.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeJwsValidatorLogConstant {

    private AppleAcmeJwsValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String JWS_VERIFYING = "Verifying an ACME JWS: connectionId={}, path={}";
    public static final String JWS_VERIFIED = "Verified an ACME JWS: connectionId={}, accountId={}";
    public static final String JWS_REFUSED = "Refused an ACME JWS: connectionId={}, path={}, reason={}";
    public static final String ACCOUNT_KEY_UNREADABLE = "The stored key of ACME account {} does not read";

    // ── Refusal reasons ─────────────────────────────────────────────────────
    public static final String REASON_MALFORMED = "MALFORMED";
    public static final String REASON_HEADER = "HEADER";
    public static final String REASON_ACCOUNT = "ACCOUNT";
    public static final String REASON_SIGNATURE = "SIGNATURE";
    public static final String REASON_ENROLLMENT_CLOSED = "ENROLLMENT_CLOSED";
    public static final String REASON_NONCE = "NONCE";
}
