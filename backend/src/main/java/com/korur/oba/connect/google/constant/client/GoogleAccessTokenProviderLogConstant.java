package com.korur.oba.connect.google.constant.client;

/**
 * Purpose:
 * Log messages of the Google sign-in. They name at most the call, never an assertion, a token or the service
 * account.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public final class GoogleAccessTokenProviderLogConstant {

    private GoogleAccessTokenProviderLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SIGNING_IN = "Signing in to Google";
    public static final String SIGNED_IN = "Signed in to Google";
    public static final String ASSERTION_SIGNED = "Assertion signed for the Google connection";
    public static final String BUILDING_REQUEST = "Building the request to Google: call={}";
    public static final String REQUEST_BUILT = "Request to Google built: call={}";
}
