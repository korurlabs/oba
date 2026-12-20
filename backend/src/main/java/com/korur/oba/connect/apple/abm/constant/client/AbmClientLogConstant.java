package com.korur.oba.connect.apple.abm.constant.client;

/**
 * Log messages of the ABM client. They name the operation, counts and statuses, never a token,
 * secret, session value, cursor or serial number.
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
    public static final String FETCHING_DEVICES = "Fetching ABM devices, continuing a cursor: {}";
    public static final String SYNCING_DEVICES = "Syncing ABM devices since a cursor";
    public static final String DEVICES_FETCHED = "Fetched {} ABM devices, more to follow: {}";
    public static final String DEFINING_PROFILE = "Defining an ABM enrollment profile for {} devices";
    public static final String PROFILE_DEFINED = "Defined ABM enrollment profile {}";
    public static final String ASSIGNING_PROFILE = "Assigning ABM enrollment profile {} to {} devices";
    public static final String PROFILE_ASSIGNED = "Assigned ABM enrollment profile {}: {} devices answered";
    public static final String SESSION_REJECTED_RENEWING = "ABM {} answered 401: renewing the session once";
    public static final String THROTTLED_RETRYING = "ABM {} answered {} on attempt {}: retrying after {} ms";
    public static final String CURSOR_REFUSED = "ABM {} refused the cursor as expired or unknown";
    public static final String CALL_FAILED_STATUS = "ABM {} failed with status {}";
    public static final String CALL_FAILED_IO = "ABM {} failed without an answer: {}";
    public static final String ANSWER_TOO_LARGE = "ABM {} answered more than {} bytes";
    public static final String ANSWER_UNREADABLE = "ABM {} answered a body that is not the JSON Apple publishes: {}";
    public static final String SESSION_VALUE_MISSING = "ABM answered the session call without a session value";
    public static final String WAIT_INTERRUPTED = "Waiting to retry ABM {} was interrupted";
    public static final String SIGNING_FAILED = "Signing the ABM session request failed";
}
