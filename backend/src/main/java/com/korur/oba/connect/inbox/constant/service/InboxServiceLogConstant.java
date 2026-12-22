package com.korur.oba.connect.inbox.constant.service;

/**
 * Purpose:
 * Log messages of storing inbox notifications, marking them as read and announcing both changes.
 *
 * Bigger picture:
 * They tell how many recipients were left after each step and what was marked as read, so a missing
 * notification or an unexpected unread count can be explained. They carry ids, counts and enum
 * values only, because the subject and the path can hold text that only the recipients may read.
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

    public static final String SELECTING_RECIPIENTS = "Selecting inbox recipients: given={}";
    public static final String RECIPIENTS_SELECTED = "Selected inbox recipients: count={}";

    public static final String SELECTING_PEOPLE = "Selecting people: recipients={}, usersFound={}";
    public static final String PEOPLE_SELECTED = "Selected people to notify: count={}";

    public static final String BUILDING_NOTIFICATIONS = "Building inbox notifications: people={}";
    public static final String NOTIFICATIONS_BUILT = "Built inbox notifications: count={}";

    public static final String STORING_NOTIFICATIONS = "Storing inbox notifications: count={}";
    public static final String NO_RECIPIENT_LEFT =
            "No inbox recipient left, nothing stored: organizationId={}, app={}, kind={}";
    public static final String NOTIFICATIONS_CREATED =
            "Inbox notifications created: organizationId={}, app={}, kind={}, count={}";
    public static final String NOTIFICATIONS_STORED = "Stored inbox notifications: count={}";

    public static final String MARKING_READ = "Marking inbox notification {} as read";
    public static final String MARKED_READ =
            "Marked inbox notification {} as read: unreadCount={}";

    public static final String MARKING_ALL_READ = "Marking all inbox notifications as read";
    public static final String MARKED_ALL_READ =
            "Marked all inbox notifications as read: unreadCount={}";

    public static final String FINDING_OPEN_APPS = "Finding the apps the user can open";
    public static final String OPEN_APPS_FOUND = "Found the apps the user can open: count={}";

    public static final String STORING_READING = "Storing the reading of inbox notification {}";
    public static final String ALREADY_READ =
            "Inbox notification {} was already read, nothing stored";
    public static final String NOTIFICATION_READ = "Inbox notification read: notificationId={}";
    public static final String READING_STORED = "Stored the reading of inbox notification {}";

    public static final String STORING_READING_EVERYTHING =
            "Storing the reading of all inbox notifications: apps={}";
    public static final String NO_OPEN_APP = "No app the user can open, nothing marked as read";
    public static final String NOTHING_UNREAD = "No unread inbox notification, nothing announced";
    public static final String ALL_NOTIFICATIONS_READ = "Inbox notifications read: count={}";
    public static final String READING_EVERYTHING_STORED =
            "Stored the reading of all inbox notifications: count={}";
}
