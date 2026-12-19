package com.korur.oba.connect.livekit.constant.helper;

/**
 * Log messages of signing LiveKit access tokens. They never hold a token or the secret.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class LiveKitTokenHelperLogConstant {

    private LiveKitTokenHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SIGNING = "Signing a LiveKit token for room {}";
    public static final String SIGNED = "Signed a LiveKit token for room {} valid until {}";
    public static final String NOT_CONFIGURED = "LiveKit token not signed: the integration is not configured";
    public static final String SIGNING_FAILED = "Signing a LiveKit token for room {} failed";
}
