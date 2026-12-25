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
    public static final String CHANGE_REFUSED = "Stalwart refused a change in mailbox {}: type={}";
    public static final String CREATION_UNCLEAR = "Stalwart did not say whether it created a mail in mailbox {}";
    public static final String SENDING_UNCLEAR = "Stalwart did not say whether it took a mail of mailbox {}";
}
