package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of keeping mail accounts in line with memberships. They name ids, never an address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
public final class MailAccountLogConstant {

    private MailAccountLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ALL_REQUESTED = "The mail accounts of an organization are to be queued";
    public static final String ALL_QUEUED = "Queued the mail accounts of an organization: members={}";
    public static final String EVERYBODY_REQUESTED = "Queueing the mail accounts of every organization";
    public static final String EVERYBODY_QUEUED = "Queued the mail accounts of every organization: members={}";
    public static final String EVERYBODY_SKIPPED = "No mail accounts are queued: Oba has no key to manage them";
    public static final String START_FAILED = "The mail accounts were not queued at the start. An administrator "
            + "can ask for it with POST /mail/accounts/sync";
    public static final String QUEUEING = "Queueing mail accounts: user={}, organization={}";
    public static final String QUEUED = "Queued {} mail accounts: user={}, organization={}";
    public static final String SYNC_REQUESTED = "Mail account of user {} in organization {} is to be brought in line";
    public static final String SYNC_COMPLETED = "Mail account of user {} in organization {} was handled";
    public static final String ACCOUNT_LOOKUP = "Looking up the mail account of user {} in organization {}";
    public static final String ACCOUNT_LOOKED_UP = "Looked up the mail account of user {}: known={}";
    public static final String OPENING_FOR_VISITOR =
            "User {} opens their mailbox in organization {} for the first time";
    public static final String OPENED_FOR_VISITOR = "Handled the first visit of user {} in organization {}";
    public static final String SKIPPED = "User {} gets no mail account in organization {}";
    public static final String SYNCING =
            "Bringing the mail accounts of user {} in line: entitled={}, earlier={}";
    public static final String SYNCED = "The mail accounts of user {} are in line: open={}, blocked={}";
    public static final String RECORDING = "Writing down that mail account {} is of user {}";
    public static final String RECORDED = "Wrote down that mail account {} is of user {}: new={}";
}
