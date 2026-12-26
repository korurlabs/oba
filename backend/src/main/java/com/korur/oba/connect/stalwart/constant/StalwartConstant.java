package com.korur.oba.connect.stalwart.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * Settings of the JMAP protocol as Oba speaks it with Stalwart: the paths, the capabilities a request names,
 * the errors that mean a mailbox is out of reach, and the timeouts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-26
 */
public final class StalwartConstant {

    private StalwartConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.stalwart";

    // The session names addresses built from the server's public name, so Oba uses these fixed paths instead.
    public static final String SESSION_PATH = "/jmap/session";
    public static final String API_PATH = "/jmap/";

    public static final String DOWNLOAD_PATH = "/jmap/download/";
    public static final String UPLOAD_PATH = "/jmap/upload/{accountId}/";

    // The server's word for any limit a request can break. It names the one in a field of its own: only a limit of what
    // runs at the same time is over soon.
    public static final String LIMIT_ERROR = "urn:ietf:params:jmap:error:limit";
    public static final String LIMIT_REQUESTS = "maxConcurrentRequests";
    public static final String LIMIT_UPLOADS = "maxConcurrentUpload";
    public static final Duration UPLOAD_RETRY_AFTER = Duration.ofSeconds(5);

    // The server works on four requests of a person at a time, and an open page can ask for more than that at once.
    public static final int REQUEST_ATTEMPTS = 10;
    public static final Duration REQUEST_WAIT = Duration.ofMillis(250);
    public static final Duration REQUEST_RETRY_AFTER = Duration.ofSeconds(5);

    public static final String CAPABILITY_CORE = "urn:ietf:params:jmap:core";
    public static final String CAPABILITY_MAIL = "urn:ietf:params:jmap:mail";
    public static final String CAPABILITY_SUBMISSION = "urn:ietf:params:jmap:submission";
    public static final String CAPABILITY_CALENDARS = "urn:ietf:params:jmap:calendars";
    public static final String CAPABILITY_CALENDARS_PARSE = "urn:ietf:params:jmap:calendars:parse";

    // A request may only name capabilities the token's scopes allow, so each kind of request names its own.
    public static final List<String> USING_MAIL = List.of(CAPABILITY_CORE, CAPABILITY_MAIL);
    public static final List<String> USING_SUBMISSION = List.of(CAPABILITY_CORE, CAPABILITY_MAIL,
            CAPABILITY_SUBMISSION);

    public static final List<String> USING_CALENDARS = List.of(CAPABILITY_CORE, CAPABILITY_CALENDARS,
            CAPABILITY_CALENDARS_PARSE);

    public static final String ANSWER_ERROR = "error";

    // A method was to use what an earlier one in the same request creates, and that one created nothing.
    public static final String REFERENCE_MISSING_ERROR = "invalidResultReference";

    // How the server's answer for one address starts: a number that begins with 5 will not change at another try.
    public static final String REPLY_LASTING = "5";
    // The sender has reached the most recipients of an hour. Other answers with 452 have other causes, such as a disk.
    public static final String REPLY_OVER_LIMIT = "452 4.4.5 ";

    // Two changes came at the same moment, and the server did only the other one.
    public static final String CONFLICT_ERROR = "serverUnavailable";
    // Of the changes that collide one is done each time, and the waits differ so that the others do not collide again.
    public static final int CONFLICT_ATTEMPTS = 6;
    public static final int CONFLICT_WAIT_MIN_MILLIS = 50;
    public static final int CONFLICT_WAIT_MAX_MILLIS = 300;

    // The mailbox is no longer as the caller saw it, so the method did nothing.
    public static final String STATE_CHANGED_ERROR = "stateMismatch";

    // A list was to go on after something that is no longer in it.
    public static final String PAGE_START_MISSING_ERROR = "anchorNotFound";

    // One answer for all of them: whether a mailbox exists is not told to someone who may not open it.
    public static final Set<String> MAILBOX_OUT_OF_REACH_ERRORS = Set.of("accountNotFound", "forbidden",
            "accountNotSupportedByMethod");

    // The user can open this mailbox, but only read it.
    public static final String ANSWER_READ_ONLY = "accountReadOnly";

    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(20);
}
