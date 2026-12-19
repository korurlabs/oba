package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages of the Apple credential provider. They name credentials and expiry dates, never key material.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialProviderLogConstant {

    private AppleCredentialProviderLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CREDENTIALS_LOADING = "Loading the Ulak Apple and device credentials";
    public static final String CREDENTIALS_LOADED = "Loaded the Ulak Apple and device credentials";
    public static final String ORGANIZATION_CONFIGURED = "Ulak manages the Macs of organization {}";
    public static final String ORGANIZATION_NOT_CONFIGURED =
            "Ulak organization not configured: ULAK_ORGANIZATION_ID is blank";
    public static final String CERTIFICATE_LOADED = "Ulak {} credential loaded, its certificate is valid until {}";
    public static final String CERTIFICATE_NOT_CONFIGURED = "Ulak {} credential not configured: the capability is off";
    public static final String ABM_TOKEN_LOADED = "Ulak Apple Business Manager server token loaded";
    public static final String ABM_TOKEN_NOT_CONFIGURED =
            "Ulak Apple Business Manager server token not configured: the capability is off";
}
