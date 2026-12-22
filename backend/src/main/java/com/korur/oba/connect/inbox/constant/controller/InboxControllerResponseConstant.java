package com.korur.oba.connect.inbox.constant.controller;

/**
 * Purpose:
 * Response messages of the inbox endpoints.
 *
 * Bigger picture:
 * A client receives these texts in the message field of the response, next to the data.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public final class InboxControllerResponseConstant {

    private InboxControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_NOTIFICATIONS_RETRIEVED = "Notifications retrieved successfully";
    public static final String RESPONSE_UNREAD_COUNT_RETRIEVED = "Unread notification count retrieved successfully";
    public static final String RESPONSE_NOTIFICATION_READ = "Notification marked as read successfully";
    public static final String RESPONSE_ALL_NOTIFICATIONS_READ = "All notifications marked as read successfully";
}
