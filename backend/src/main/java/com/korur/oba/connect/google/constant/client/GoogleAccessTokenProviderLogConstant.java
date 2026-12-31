package com.korur.oba.connect.google.constant.client;

/**
 * Purpose:
 * Log messages of the Google sign-in. They name the call, a status or the class of an exception, never an
 * assertion, a token, the service account or the body of an answer.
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
    public static final String SENDING_REQUEST = "Sending the request to Google: call={}";
    public static final String REQUEST_ANSWERED = "Google answered the request: call={}";
    public static final String READING_ANSWER = "Reading Google's answer: call={}";
    public static final String ANSWER_READ = "Google's answer read: call={}";
    public static final String ATTEMPT_FAILED = "An attempt to reach Google failed: call={}, attempt={}, cause={}";
    public static final String UNREACHABLE = "Google could not be reached: call={}, attempts={}, last cause={}";
    public static final String WAIT_INTERRUPTED = "Interrupted while waiting to repeat a request to Google: call={}";
    public static final String REFUSED = "Google refused the request: call={}, status={}";
    public static final String STATUS_UNUSABLE = "Google answered with an unusable status: call={}, status={}";
    public static final String ANSWER_TOO_LARGE = "Google's answer is too large: call={}, limit in bytes={}";
    public static final String ANSWER_UNREADABLE = "Google's answer is not the expected JSON: call={}, cause={}";
}
