package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the ACME orders. They name ids, never a ClientIdentifier or a token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeOrderServiceLogConstant {

    private AppleAcmeOrderServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ORDER_CREATING = "Placing an ACME order for account {}";
    public static final String ORDER_CREATED = "Placed ACME order {} for account {}, enrollment request {}";
    public static final String ORDER_READING = "Reading ACME {} {} for account {}";
}
