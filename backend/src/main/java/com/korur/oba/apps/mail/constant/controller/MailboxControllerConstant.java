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
    public static final String ACCOUNTS_REQUEST = "Mail request received: accounts";
    public static final String ACCOUNTS_COMPLETED = "Mail request completed: accounts";
    public static final String DELETE_REQUEST = "Mail request received: delete";
    public static final String DELETE_COMPLETED = "Mail request completed: delete";
    public static final String DRAFT_REQUEST = "Mail request received: draft";
    public static final String DRAFT_COMPLETED = "Mail request completed: draft";
    public static final String DRIVE_REQUEST = "Mail request received: drive";
    public static final String DRIVE_COMPLETED = "Mail request completed: drive";
    public static final String FILE_REQUEST = "Mail request received: file";
    public static final String FILE_COMPLETED = "Mail request completed: file";
    public static final String GET_REQUEST = "Mail request received: get";
    public static final String GET_COMPLETED = "Mail request completed: get";
    public static final String LIST_REQUEST = "Mail request received: list";
    public static final String LIST_COMPLETED = "Mail request completed: list";
    public static final String MOVE_REQUEST = "Mail request received: move";
    public static final String MOVE_COMPLETED = "Mail request completed: move";
    public static final String READ_REQUEST = "Mail request received: read";
    public static final String READ_COMPLETED = "Mail request completed: read";
    public static final String REPLY_REQUEST = "Mail request received: reply";
    public static final String REPLY_COMPLETED = "Mail request completed: reply";
    public static final String SEND_REQUEST = "Mail request received: send";
    public static final String SEND_COMPLETED = "Mail request completed: send";
    public static final String UNDO_REQUEST = "Mail request received: undo";
    public static final String UNDO_COMPLETED = "Mail request completed: undo";
    public static final String UPLOAD_REQUEST = "Mail request received: upload";
    public static final String UPLOAD_COMPLETED = "Mail request completed: upload";

    public static final String ACCOUNTS_QUEUED = "Mailboxes are being prepared";
    public static final String MAILS_RETRIEVED = "Mails retrieved successfully";
    public static final String MAIL_RETRIEVED = "Mail retrieved successfully";
    public static final String MAIL_MOVED = "Mail moved successfully";
    public static final String MAIL_DELETED = "Mail deleted successfully";
    public static final String MAIL_MARKED_READ = "Mail marked as read successfully";
    public static final String CHANGE_UNDONE = "Change undone successfully";
    public static final String DRAFT_SAVED = "Draft saved successfully";
    public static final String FILE_SAVED = "File saved in Drive successfully";
    public static final String FILE_UPLOADED = "File uploaded successfully";
    public static final String EVENTS_COMPLETED = "Mail request completed: events";
    public static final String EVENTS_LISTED = "Events listed successfully";
    public static final String EVENTS_REQUEST = "Mail request received: events";
    public static final String SENDING_ENDED = "Sending ended, the outcome says whether the mail was sent";
    public static final String COUNTS_RETRIEVED = "Mail counts retrieved successfully";

    // Tells the browser to save the file as it is and not to guess what it could show.
    public static final String HEADER_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    public static final String VALUE_NO_GUESSING = "nosniff";
    public static final String ANSWER_REQUEST = "Mail request received: invitation answer";
    public static final String ANSWER_COMPLETED = "Mail request completed: invitation answer";
    public static final String INVITATION_ANSWERED = "Invitation answered successfully";
}
