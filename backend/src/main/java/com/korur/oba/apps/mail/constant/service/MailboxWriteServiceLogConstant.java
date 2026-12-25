package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of the service that writes and sends mail. They name ids only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxWriteServiceLogConstant {

    private MailboxWriteServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DRAFT_SAVING = "Saving a draft in place of {}";
    public static final String DRAFT_SAVED = "Saved draft {}";
    public static final String MAIL_SENDING = "Sending a mail from {}";
    public static final String MAIL_SENT = "Sending mail {} ended: outcome={}";
    public static final String REPLY_SENDING = "Sending a reply to mail {}";
    public static final String FILE_UPLOADED = "Uploaded file {}";
    public static final String FILE_UPLOADING = "Uploading a file of {} bytes";
    public static final String REPLY_SENT = "Sending reply {} to mail {} ended: outcome={}";
}
