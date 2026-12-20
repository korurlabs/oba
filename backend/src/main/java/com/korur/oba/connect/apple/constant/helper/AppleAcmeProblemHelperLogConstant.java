package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages for refusing an ACME request with a problem document. They name the connection, the
 * error type and the status, never a value of the request.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeProblemHelperLogConstant {

    private AppleAcmeProblemHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROBLEM_ANSWERED = "Refused an ACME request: connectionId={}, type={}, status={}";
    public static final String PROBLEM_WRITE_FAILED = "Could not write the ACME problem document: connectionId={}";
    public static final String UNEXPECTED_ERROR = "An ACME request failed unexpectedly: connectionId={}";
    public static final String REQUEST_UNREADABLE =
            "Refused an ACME request the endpoint cannot read: connectionId={}, exception={}";
}
