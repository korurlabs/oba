package com.korur.oba.connect.inbox.constant.listener;

/**
 * Purpose:
 * Log messages of sending members their new unread inbox count.
 *
 * Bigger picture:
 * They tell how many members were due a count and how many got one, so a badge that did not change
 * can be explained. The organization is in the logging context, so no message repeats it.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class InboxRealtimeListenerLogConstant {

    private InboxRealtimeListenerLogConstant() {
        // Private constructor to prevent instantiation.
    }

    public static final String SIGNALLING_MEMBERS = "Signalling unread inbox counts: members={}";
    public static final String MEMBERS_SIGNALLED = "Signalled unread inbox counts: members={}";

    public static final String SENDING_UNREAD_COUNTS = "Sending each member their unread inbox count: toSignal={}";
    public static final String UNREAD_COUNTS_SENT =
            "Sent the members their unread inbox counts: signalled={}, failed={}";
    public static final String MEMBER_NOT_SIGNALLED =
            "Signalling the unread inbox count failed, the inbox change stays stored: userId={}";
}
