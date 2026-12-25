package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of writing and sending mail on Stalwart. They name ids and the server's error types only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartSubmissionClientLogConstant {

    private StalwartSubmissionClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String IDENTITIES_LISTING = "Listing the addresses mailbox {} sends from";
    public static final String IDENTITIES_LISTED = "Listed {} addresses mailbox {} sends from";
    public static final String MAIL_CREATING = "Creating a mail in mailbox {}";
    public static final String MAIL_CREATED = "Created mail {}";
    public static final String MAIL_SENDING = "Sending a mail from mailbox {}";
    public static final String MAIL_SENT = "Handed mail {} over to be sent: submission={}";
    public static final String MAIL_FINDING = "Looking for a mail that was sent before in mailbox {}";
    public static final String MAIL_FOUND = "Looked for a mail that was sent before in mailbox {}: copies={}";
    public static final String SENDING_FINDING = "Reading the sending of mail {}";
    public static final String SENDING_FOUND = "Read the sending of mail {}: found={}";
    public static final String SENDING_CANCELING = "Canceling submission {} of mailbox {}";
    public static final String SENDING_CANCELED = "Canceled submission {}: inTime={}";
    public static final String ATTACHMENTS_TOO_LARGE = "The files of a new mail in mailbox {} are too large together";
    public static final String CHANGE_REFUSED = "Stalwart refused a change in mailbox {}: type={}";
    public static final String CREATION_UNCLEAR = "Stalwart did not say whether it created a mail in mailbox {}";
    public static final String MAIL_NOT_SENT = "Sent nothing from mailbox {}, which changed since it was looked at";
    public static final String STATE_MISSING = "Stalwart did not say which state mailbox {} is in";
    public static final String SENDING_UNCLEAR = "Stalwart did not say whether it took a mail of mailbox {}";
}
