package com.korur.oba.apps.mail.constant;

/**
 * What the user is told about a mail that cannot be taken as it was written.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailboxWriteMessageConstant {

    private MailboxWriteMessageConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SEND_ID_REQUIRED = "A mail to send needs an id of its own";
    public static final String SENDER_REQUIRED = "Choose the address to send from";
    public static final String RECIPIENT_REQUIRED = "A recipient is required, which may be empty in a draft";
    public static final String RECIPIENT_WRONG = "A recipient is one line of at most 320 characters";
    public static final String SUBJECT_REQUIRED = "A subject is required, which may be empty";
    public static final String SUBJECT_WRONG = "A subject is one line of at most 900 characters";
    public static final String TEXT_REQUIRED = "Write a text first";
    public static final String TEXT_TOO_LONG = "A text has at most 200000 characters";
    public static final String DRAFT_ID_WRONG = "This is no id of a mail";
    public static final String FILES_REQUIRED = "A list of files is required, which may be empty";
    public static final String FILES_TOO_MANY = "A mail has at most 20 files";
    public static final String FILE_ID_WRONG = "This is no id of a file";
    public static final String FILE_NAME_WRONG = "A file has a name of at most 200 characters";
    public static final String CONTENT_TYPE_WRONG = "This is no type of a file";
}
