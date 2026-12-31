package com.korur.oba.connect.google.constant.client;

/**
 * Purpose:
 * Log messages of sending requests to Google. They name the call, a status or the class of an exception, never the
 * address, a header or the body of a request, nor the body of an answer.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public final class GoogleRequestSenderLogConstant {

    private GoogleRequestSenderLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CALLING_GOOGLE = "Calling Google: call={}";
    public static final String GOOGLE_CALLED = "Google called: call={}";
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
