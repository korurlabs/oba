package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the ACME accounts. They name ids, never a key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeAccountServiceLogConstant {

    private AppleAcmeAccountServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ACCOUNT_KEY_FINDING = "Finding the key of ACME account {} of connection {}";
    public static final String ACCOUNT_KEY_FOUND = "Found the key of ACME account {}: {}";
    public static final String ACCOUNT_REGISTERING = "Registering an ACME account on connection {}";
    public static final String ACCOUNT_REGISTERED = "Registered ACME account {}: created={}";
    public static final String ACCOUNT_KEY_THUMBPRINT_FAILED =
            "Computing the thumbprint of a verified ACME account key on connection {} failed";
    public static final String ACCOUNT_RACE_LOST =
            "A concurrent new-account stored the same key first on connection {}; answering its account";
}
