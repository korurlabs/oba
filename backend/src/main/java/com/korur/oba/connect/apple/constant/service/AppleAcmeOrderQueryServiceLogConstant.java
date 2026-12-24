package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the reads of ACME orders, authorizations and challenges. They name ids and
 * statuses, never a ClientIdentifier or a token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeOrderQueryServiceLogConstant {

    private AppleAcmeOrderQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ORDER_READING = "Reading ACME {} {} for account {}";
    public static final String ORDER_READ = "Read ACME {} {} for account {}: status={}";
}
