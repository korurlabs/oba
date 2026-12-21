package com.korur.oba.connect.inbox.constant.service;

/**
 * Purpose:
 * Log messages of storing inbox notifications and announcing them to the people notified.
 *
 * Bigger picture:
 * They tell how many recipients were left after each step, so a missing notification can be
 * explained. They carry ids, counts and enum values only, because the subject and the path can hold
 * text that only the recipients may read.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class InboxServiceLogConstant {

    private InboxServiceLogConstant() {
        // Private constructor to prevent instantiation.
    }

    public static final String NOTIFYING_RECIPIENTS =
            "Notifying inbox recipients: organizationId={}, app={}, kind={}";
    public static final String RECIPIENTS_NOTIFIED = "Notified inbox recipients: count={}";

    public static final String SELECTING_RECIPIENTS =
            "Selecting inbox recipients other than the actor: given={}";
    public static final String RECIPIENTS_SELECTED =
            "Selected inbox recipients other than the actor: count={}";

    public static final String SELECTING_PEOPLE =
            "Selecting people to notify in the inbox: recipients={}, usersFound={}";
    public static final String PEOPLE_SELECTED = "Selected people to notify in the inbox: count={}";

    public static final String BUILDING_NOTIFICATIONS = "Building inbox notifications: people={}";
    public static final String NOTIFICATIONS_BUILT = "Built inbox notifications: count={}";

    public static final String STORING_NOTIFICATIONS =
            "Storing and announcing inbox notifications: count={}";
    public static final String NO_RECIPIENT_LEFT =
            "No inbox recipient left, nothing stored: organizationId={}, app={}, kind={}";
    public static final String NOTIFICATIONS_CREATED =
            "Inbox notifications created: organizationId={}, app={}, kind={}, count={}";
    public static final String NOTIFICATIONS_STORED =
            "Stored and announced inbox notifications: count={}";
}
