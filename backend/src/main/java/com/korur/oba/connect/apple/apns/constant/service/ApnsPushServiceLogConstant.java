package com.korur.oba.connect.apple.apns.constant.service;

/**
 * Log messages of the push service and the certificate alert. They name enrollments and connections by
 * id, never a token, the push magic or a key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ApnsPushServiceLogConstant {

    private ApnsPushServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PUSHING_ENROLLMENT = "Pushing an enrollment: organizationId={}, enrollmentId={}";
    public static final String NO_PUSH_TARGET =
            "No push sent, the enrollment is not ACTIVE or has no push token: enrollmentId={}";
    public static final String ENROLLMENT_PUSHED = "Pushed an enrollment: enrollmentId={}, outcome={}";
    public static final String CERTIFICATE_MISSING =
            "No push sent, the organization's Apple connection has no push certificate: organizationId={}";
    public static final String CERTIFICATE_REJECTED =
            "Apple refused the push certificate: connectionId={}, enrollmentId={}";
    public static final String PUSH_REFUSED = "Apple refused the push: connectionId={}, enrollmentId={}";
    public static final String CONNECTION_MARKED_FAILING = "Marked the Apple connection FAILING: connectionId={}";
    public static final String CONNECTION_GONE = "The Apple connection is gone, nothing marked: connectionId={}";
}
