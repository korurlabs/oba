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

    public static final String COUNTS_RETRIEVED = "Mail counts retrieved successfully";
}
