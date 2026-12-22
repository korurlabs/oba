package com.korur.oba.connect.inbox.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.realtime.constant.RealtimeConstant;

/**
 * Dispatch settings, realtime names and validation rules of the inbox notification domain.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class InboxConstant {

    private InboxConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Dispatch ---
    public static final String EXECUTOR_BEAN_NAME = "inboxExecutor";
    public static final String EXECUTOR_THREAD_PREFIX = "inbox-";

    // --- Realtime ---
    // Clients subscribe to the queue and switch on the signal type, so both are part of the wire contract.
    public static final String REALTIME_CONSUMER = "inbox";
    public static final String USER_QUEUE = "/queue/inbox";
    public static final String USER_QUEUE_SUBSCRIPTION = RealtimeConstant.USER_DESTINATION_PREFIX + USER_QUEUE;
    public static final String SIGNAL_UNREAD_CHANGED = "INBOX_UNREAD_CHANGED";

    // --- Entity fields ---
    // Property names of InboxNotification, not column names: a query names the entity's properties.
    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_RECIPIENT_ID = "recipientId";
    public static final String FIELD_APP = "app";
    public static final String FIELD_READ_AT = "readAt";
    public static final String FIELD_CREATED_AT = "createdAt";

    // --- Validation ---
    // The database checks the same rules.
    public static final int SUBJECT_MAX_LENGTH = 300;
    public static final int PATH_MAX_LENGTH = 500;
    // Mirrors inbox_notifications_path_ck: a single leading slash, then no backslash, control
    // character or whitespace, because a browser turns "/\host" or a slash followed by a tab into
    // "//host", an open redirect. The notify validator checks a path with matches() against it
    // before saving, so a refused path never reaches the database check. Percent-encoded forms such
    // as "/%2F%2Fhost" pass, so consumers use the path as stored, never decode it, and navigate only
    // within the app router.
    public static final String PATH_REGEX = "^/[^/\\\\\\p{Cntrl}\\s][^\\\\\\p{Cntrl}\\s]*$";
}
