package com.korur.oba.shrine.mention.constant.listener;

/**
 * Purpose:
 * Log messages of telling newly mentioned users about the source that names them in the inbox.
 *
 * Bigger picture:
 * They tell at which check a notification stopped, so a missing one can be explained. They carry types, ids and
 * counts only, never the label, the subject or the path, because only those who may read the source may see what
 * it is called. The organization is in the logging context of every line.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class MentionInboxListenerLogConstant {

    private MentionInboxListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String MENTIONS_NOTIFYING = "Notifying the users newly mentioned in {} {}: mentioned={}";
    public static final String MENTIONS_NOTIFIED =
            "Finished notifying the users newly mentioned in {} {}: mentioned={}, readers={}";

    public static final String SOURCE_FINDING = "Finding {} {} as user {} reads it";
    public static final String SOURCE_FOUND = "Found {} {} as user {} reads it";
    public static final String SOURCE_WITHOUT_APP = "{} {} belongs to no app and has no page, nobody is notified";
    public static final String ACTOR_WITHOUT_ACCESS =
            "User {} with status {} may not open app {}, nobody is notified of {} {}";
    public static final String SOURCE_NOT_READABLE =
            "{} {} is gone or user {} may not read it, nobody is notified";

    public static final String READERS_FINDING = "Finding who may read {} {}: mentioned={}";
    public static final String READERS_FOUND = "Found who may read {} {}: withAppAccess={}, readers={}";

    public static final String READERS_NOTIFYING = "Handing the readers of {} {} to the inbox: readers={}";
    public static final String READERS_NOTIFIED = "Handed the readers of {} {} to the inbox: readers={}";
    public static final String NO_READER = "No newly mentioned user may read {} {}, the inbox is not asked";

    public static final String MENTION_NOTIFICATION_FAILED =
            "Notifying the users newly mentioned in {} {} failed, the mentions stay without a notification";
}
