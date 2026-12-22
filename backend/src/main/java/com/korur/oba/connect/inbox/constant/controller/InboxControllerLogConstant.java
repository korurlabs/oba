package com.korur.oba.connect.inbox.constant.controller;

/**
 * Purpose:
 * Log messages of the inbox endpoints.
 *
 * Bigger picture:
 * Every log line already carries the caller and the organization, so a message adds only the outcome.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public final class InboxControllerLogConstant {

    private InboxControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String LIST_REQUEST = "Received request to list inbox notifications";
    public static final String LIST_COMPLETED = "List inbox notifications request completed: returned={}, total={}";

    public static final String UNREAD_COUNT_REQUEST = "Received request to count unread inbox notifications";
    public static final String UNREAD_COUNT_COMPLETED = "Count unread inbox notifications request completed: count={}";

    public static final String MARK_READ_REQUEST = "Received request to mark an inbox notification as read";
    public static final String MARK_READ_COMPLETED =
            "Mark inbox notification as read request completed: unreadCount={}";

    public static final String MARK_ALL_READ_REQUEST = "Received request to mark all inbox notifications as read";
    public static final String MARK_ALL_READ_COMPLETED =
            "Mark all inbox notifications as read request completed: unreadCount={}";
}
