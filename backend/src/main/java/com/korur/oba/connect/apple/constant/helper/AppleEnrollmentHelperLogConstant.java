package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages for deciding whether a new Mac may enroll through an Apple connection. They name the
 * connection and its status, never a credential.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleEnrollmentHelperLogConstant {

    private AppleEnrollmentHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DECIDING_ENROLLMENT = "Deciding whether connection {} in status {} is open for enrollment";
    public static final String ENROLLMENT_DECIDED = "Decided enrollment for connection {}: open={}";
}
