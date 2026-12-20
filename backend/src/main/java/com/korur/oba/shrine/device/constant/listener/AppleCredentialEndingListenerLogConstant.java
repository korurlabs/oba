package com.korur.oba.shrine.device.constant.listener;

/**
 * Log message constants for the tickets and emails that a credential of an Apple connection ends.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialEndingListenerLogConstant {

    private AppleCredentialEndingListenerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CREDENTIAL_ENDING_REPORTED =
            "Apple credential expiry reported: connectionId={}, credential={}, notAfter={}, outcome={}";
    public static final String CREDENTIAL_ENDING_REPORT_FAILED =
            "Apple credential expiry could not be reported: connectionId={}, credential={}";
    public static final String WARNING_EMAIL_FAILED =
            "Apple credential warning could not be emailed: connectionId={}, credential={}";
}
