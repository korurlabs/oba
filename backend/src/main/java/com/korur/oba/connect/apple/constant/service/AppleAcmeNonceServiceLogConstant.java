package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the ACME nonces. They name the connection and the outcome, never a nonce.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeNonceServiceLogConstant {

    private AppleAcmeNonceServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String NONCE_ISSUING = "Issuing an ACME nonce: connectionId={}";
    public static final String NONCE_ISSUED = "Issued an ACME nonce: connectionId={}, expiredDeleted={}";
    public static final String NONCE_SPENDING = "Spending an ACME nonce: connectionId={}";
    public static final String NONCE_SPENT = "Spent an ACME nonce: connectionId={}, accepted={}";
}
