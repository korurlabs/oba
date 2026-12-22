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
 * @updated 2026-12-21
 */
public final class InboxControllerLogConstant {

    private InboxControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String UNREAD_COUNT_REQUEST = "Received request to count unread inbox notifications";
    public static final String UNREAD_COUNT_COMPLETED = "Count unread inbox notifications request completed: count={}";
}
