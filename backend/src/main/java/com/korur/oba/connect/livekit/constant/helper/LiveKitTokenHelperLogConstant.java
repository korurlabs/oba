package com.korur.oba.connect.livekit.constant.helper;

/**
 * Log messages of signing LiveKit access tokens and verifying its webhooks. They never hold a token, a body or
 * the secret.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class LiveKitTokenHelperLogConstant {

    private LiveKitTokenHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SIGNING = "Signing a LiveKit token for room {}";
    public static final String SIGNED = "Signed a LiveKit token for room {} valid until {}";
    public static final String SIGNING_ROOM_LIST = "Signing a LiveKit token to list the rooms";
    public static final String SIGNED_ROOM_LIST = "Signed a LiveKit token to list the rooms valid until {}";
    public static final String NOT_CONFIGURED = "LiveKit token not signed: the integration is not configured";
    public static final String SIGNING_FAILED = "Signing a LiveKit token for room {} failed";
    public static final String VERIFYING_WEBHOOK = "Verifying a LiveKit webhook of {} bytes";
    public static final String WEBHOOK_VERIFIED = "Verified a LiveKit webhook: trusted={}";
    public static final String WEBHOOK_REFUSED = "LiveKit webhook refused: {}";
    public static final String DIGEST_UNAVAILABLE = "LiveKit webhook refused: the body digest could not be computed";
    public static final String REASON_UNREADABLE = "token missing or unreadable";
    public static final String REASON_NOT_CONFIGURED = "integration not configured";
    public static final String REASON_BAD_SIGNATURE = "wrong algorithm or signature";
    public static final String REASON_WRONG_ISSUER = "issuer is not the API key";
    public static final String REASON_EXPIRED = "token expired or without expiry";
    public static final String REASON_BODY_CHANGED = "body does not match the signed digest";
}
