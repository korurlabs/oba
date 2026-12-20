package com.korur.oba.connect.apple.abm.constant.client;

/**
 * Log messages of the ABM client. They name the operation, counts and statuses, never a token,
 * secret or session value.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AbmClientLogConstant {

    private AbmClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String OPENING_SESSION = "Opening an ABM session";
    public static final String SESSION_OPENED = "Opened an ABM session";
    public static final String FETCHING_ACCOUNT = "Fetching the ABM account";
    public static final String ACCOUNT_FETCHED = "Fetched the ABM account of MDM server {}";
    public static final String SESSION_REJECTED_RENEWING = "ABM {} answered 401: renewing the session once";
    public static final String CALL_FAILED_STATUS = "ABM {} failed with status {}";
    public static final String CALL_FAILED_IO = "ABM {} failed without an answer: {}";
    public static final String ANSWER_TOO_LARGE = "ABM {} answered more than {} bytes";
    public static final String ANSWER_UNREADABLE = "ABM {} answered a body that is not the JSON Apple publishes: {}";
    public static final String SESSION_VALUE_MISSING = "ABM answered the session call without a session value";
    public static final String SIGNING_FAILED = "Signing the ABM session request failed";
}
