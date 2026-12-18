package com.korur.oba.connect.eurooffice.constant.helper;

/**
 * Log messages of signing and verifying Euro Office tokens. They never hold a token or a claim.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EuroOfficeJwtHelperLogConstant {

    private EuroOfficeJwtHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SIGNING = "Signing a Euro Office token with {} claims";
    public static final String SIGNED = "Signed a Euro Office token valid until {}";
    public static final String NOT_CONFIGURED = "Euro Office token refused: the integration is not configured";
    public static final String SIGNING_FAILED = "Signing a Euro Office token failed";
    public static final String VERIFYING = "Verifying a Euro Office token";
    public static final String VERIFIED = "Verified a Euro Office token: trusted {}";
    public static final String TOKEN_REFUSED = "Euro Office token refused: {}";
    public static final String REASON_MISSING = "missing";
    public static final String REASON_UNREADABLE = "unreadable";
    public static final String REASON_WRONG_ALGORITHM = "not HS256";
    public static final String REASON_BAD_SIGNATURE = "signature does not match";
    public static final String REASON_EXPIRED = "expired or without expiry";
}
