package com.korur.oba.connect.apple.constant.controller;

/**
 * Log message constants for the ACME directory and new-nonce reads.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeDirectoryControllerLogConstant {

    private AppleAcmeDirectoryControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DIRECTORY_REQUEST = "Serving the ACME directory: connectionId={}";
    public static final String NONCE_REQUEST = "Serving a new ACME nonce: connectionId={}";
}
