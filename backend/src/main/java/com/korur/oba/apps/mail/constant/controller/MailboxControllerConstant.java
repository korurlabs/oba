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

    public static final String REQUEST_RECEIVED = "Mail request received: {}";
    public static final String REQUEST_COMPLETED = "Mail request completed: {}";

    public static final String MAILS_RETRIEVED = "Mails retrieved successfully";
    public static final String MAIL_RETRIEVED = "Mail retrieved successfully";
    public static final String MAIL_MOVED = "Mail moved successfully";
    public static final String MAIL_DELETED = "Mail deleted successfully";
    public static final String MAIL_MARKED_READ = "Mail marked as read successfully";
    public static final String INVITATION_ANSWERED = "Invitation answered successfully";
    public static final String CHANGE_UNDONE = "Change undone successfully";
    public static final String DRAFT_SAVED = "Draft saved successfully";
    public static final String MAIL_SENT = "Mail sent successfully";
    public static final String FILE_SAVED = "File saved in Drive successfully";
    public static final String FILE_UPLOADED = "File uploaded successfully";
    public static final String ACCOUNTS_QUEUED = "Mailboxes are being prepared";
    public static final String EVENTS_LISTED = "Events listed successfully";
    public static final String COUNTS_RETRIEVED = "Mail counts retrieved successfully";
}
