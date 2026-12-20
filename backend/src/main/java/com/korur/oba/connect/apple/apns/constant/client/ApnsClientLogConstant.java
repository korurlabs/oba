package com.korur.oba.connect.apple.apns.constant.client;

/**
 * Log messages of the APNs client. A device token appears only as its first characters, and no message
 * carries the push payload or the push magic, because both reach the Mac's management.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ApnsClientLogConstant {

    private ApnsClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PUSHING = "Pushing an MDM push: connectionId={}, token={}";
    public static final String PUSHED = "Pushed an MDM push: connectionId={}, token={}, outcome={}";
    public static final String CERTIFICATE_EXPIRED =
            "The push certificate expired, no push sent: connectionId={}, notAfter={}";
    public static final String TOKEN_UNUSABLE = "The device token is neither hex nor base64: token={}";
    public static final String PUSH_ANSWERED =
            "APNs answered a push: connectionId={}, token={}, status={}, reason={}";
    public static final String PUSH_FAILED = "APNs could not be reached: connectionId={}, token={}, cause={}";
    public static final String INTERRUPTED = "The APNs push was interrupted: connectionId={}, token={}";
    public static final String HTTP_CLIENT_SELECTING = "Selecting the APNs connection: connectionId={}";
    public static final String HTTP_CLIENT_SELECTED = "Selected the APNs connection: connectionId={}";
    public static final String HTTP_CLIENT_EVICTED = "Closed an idle APNs connection: connectionId={}";
    public static final String HTTP_CLIENT_BUILT = "Built the APNs connection for the certificate: connectionId={}";
    public static final String TLS_SETUP_FAILED = "Setting up TLS with the push certificate failed: connectionId={}";
}
