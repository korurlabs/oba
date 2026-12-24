package com.korur.oba.shrine.device.constant.service;

/**
 * Log message constants for the warnings that an Apple credential ends.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialWarningServiceLogConstant {

    private AppleCredentialWarningServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String WARNING_STARTED =
            "Apple credential warning requested: connectionId={}, credential={}, notAfter={}";
    public static final String WARNING_OUTSIDE_THRESHOLDS =
            "Apple credential warning skipped, end beyond every threshold: connectionId={}, credential={}";
    public static final String WARNING_ALREADY_SENT =
            "Apple credential warning skipped, already sent: connectionId={}, credential={}, thresholdDays={}";
    public static final String WARNING_SENT =
            "Apple credential warning emailed: connectionId={}, credential={}, thresholdDays={}, recipients={}";
}
