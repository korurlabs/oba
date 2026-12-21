package com.korur.oba.connect.apple.constant.controller;

/**
 * Log message constants for the signed ACME endpoints. They name ids, never a payload or a key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeControllerLogConstant {

    private AppleAcmeControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String NEW_ACCOUNT_REQUEST = "Serving ACME new-account: connectionId={}";
    public static final String NEW_ORDER_REQUEST = "Serving ACME new-order: connectionId={}, accountId={}";
    public static final String RESOURCE_REQUEST = "Serving ACME {} {}: accountId={}";
}
