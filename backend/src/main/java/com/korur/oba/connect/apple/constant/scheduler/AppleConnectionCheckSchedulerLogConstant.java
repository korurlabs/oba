package com.korur.oba.connect.apple.constant.scheduler;

/**
 * Log message constants for the daily check of the Apple connections.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionCheckSchedulerLogConstant {

    private AppleConnectionCheckSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECK_RUN_STARTED = "Daily Apple connection check started: connections={}";
    public static final String CHECK_RUN_COMPLETED = "Daily Apple connection check completed: connections={}, failed={}";
    public static final String CHECK_CONNECTION_FAILED = "Daily Apple connection check failed: connectionId={}";
}
