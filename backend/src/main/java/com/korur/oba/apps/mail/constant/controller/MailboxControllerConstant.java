package com.korur.oba.apps.mail.constant.controller;

/**
 * Log messages and response messages of the Mail app's controllers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxControllerConstant {

    private MailboxControllerConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String COUNT_REQUEST = "Mail request received: count";
    public static final String COUNT_COMPLETED = "Mail request completed: count";
    public static final String FILE_REQUEST = "Mail request received: file";
    public static final String FILE_COMPLETED = "Mail request completed: file";
    public static final String GET_REQUEST = "Mail request received: get";
    public static final String GET_COMPLETED = "Mail request completed: get";
    public static final String LIST_REQUEST = "Mail request received: list";
    public static final String LIST_COMPLETED = "Mail request completed: list";

    public static final String MAILS_RETRIEVED = "Mails retrieved successfully";
    public static final String MAIL_RETRIEVED = "Mail retrieved successfully";
    public static final String COUNTS_RETRIEVED = "Mail counts retrieved successfully";

    // Tells the browser to save the file as it is and not to guess what it could show.
    public static final String HEADER_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    public static final String VALUE_NO_GUESSING = "nosniff";
}
