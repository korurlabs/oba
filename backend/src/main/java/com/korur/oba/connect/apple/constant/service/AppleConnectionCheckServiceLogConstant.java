package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the daily check of one Apple connection. Arguments are ids, counts and Oba's
 * error codes, never a token, a key or Apple's message.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionCheckServiceLogConstant {

    private AppleConnectionCheckServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECK_STARTED = "Checking Apple connection: connectionId={}";
    public static final String CHECK_SKIPPED_CONNECTION_GONE =
            "Apple connection check skipped, the connection no longer exists: connectionId={}";
    public static final String CHECK_COMPLETED =
            "Apple connection check completed: connectionId={}, accountCallError={}, endingCredentials={}";
    public static final String ACCOUNT_CALL_FAILED =
            "Apple Business account call of the daily check failed: connectionId={}, errorCode={}";
    // Only the exception's class: Jackson's message quotes the JSON, which holds the token's secrets.
    public static final String STORED_TOKEN_UNREADABLE =
            "Stored Apple Business server token could not be read: connectionId={}, exceptionClass={}";
    public static final String CREDENTIAL_ENDING_PUBLISHED =
            "Apple credential ending published: connectionId={}, credential={}, notAfter={}";
}
