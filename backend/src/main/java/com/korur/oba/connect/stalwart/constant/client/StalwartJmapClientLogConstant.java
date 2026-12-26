package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of the calls to Stalwart's JMAP endpoint. They name methods, counts and statuses only: never an
 * address, a subject, a body or a token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartJmapClientLogConstant {

    private StalwartJmapClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SESSION_READING = "Reading the Stalwart session";
    public static final String SESSION_READ = "Read the Stalwart session: accounts={}";
    public static final String SESSION_WITHOUT_MAILBOX = "The Stalwart session names no mailbox of the user";
    public static final String METHODS_CALLING = "Calling {} Stalwart methods";
    public static final String METHODS_ANSWERED = "Stalwart answered {} methods";
    public static final String METHOD_OUT_OF_REACH = "Stalwart refused a mailbox: call={}, error={}";
    public static final String PAGE_START_GONE = "The list no longer has the mail to go on after: call={}";
    public static final String METHOD_READ_ONLY = "Stalwart keeps the user from changing a mailbox: call={}";
    public static final String METHOD_OUTDATED = "The mailbox changed since it was looked at: call={}";
    public static final String METHOD_FAILED = "Stalwart refused a method: call={}, error={}";
    public static final String ANSWER_MISSING = "Stalwart left a call unanswered: call={}";
    public static final String TOKEN_REFUSED = "Stalwart did not accept the user's token: path={}";
    public static final String ACCESS_REFUSED = "Stalwart refused the user access: path={}";
    public static final String STATUS_REFUSED = "Stalwart answered an error status: path={}, status={}";
    public static final String NO_JSON_OBJECT = "Stalwart answered no JSON object: path={}";
    public static final String UNREACHABLE = "Stalwart could not be reached or understood: path={}, cause={}";
    public static final String METHOD_CONFLICT = "Stalwart asks to try a method again later: call={}";
    public static final String TURN_AWAITED = "Stalwart has too many requests of the user at once: path={}, attempt={}";
    public static final String TURN_GIVEN_UP = "Stalwart stayed busy with the user's requests: path={}, attempts={}";
    public static final String TURN_WAIT_INTERRUPTED = "The wait for Stalwart was interrupted: path={}";
}
