package com.korur.oba.connect.apple.constant.validator;

/**
 * Log message constants for the connection check of ACME requests. They name the path and the outcome,
 * never a request body.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeRequestValidatorLogConstant {

    private AppleAcmeRequestValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_RESOLVING = "Resolving the Apple connection of ACME path: path={}";
    public static final String CONNECTION_RESOLVED = "Resolved the Apple connection of ACME path: path={}, found={}";
    public static final String ACCOUNT_MISSING = "No ACME account for the key and onlyReturnExisting set: connectionId={}";
}
