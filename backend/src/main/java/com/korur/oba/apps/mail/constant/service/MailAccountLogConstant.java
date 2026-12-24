package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of keeping mail accounts in line with memberships. They name ids, never an address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailAccountLogConstant {

    private MailAccountLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SYNC_QUEUED = "Queued the mail accounts of organization {}: members={}";
    public static final String QUEUEING_ALL = "User {} asked for the mail accounts of organization {}";
    public static final String QUEUEING_EVERYBODY = "Queueing the mail accounts of every organization";
    public static final String EVERYBODY_QUEUED = "{} mail accounts are compared with the memberships";
    public static final String NOT_MANAGED = "Mail accounts are not managed here";
    public static final String START_FAILED = "The mail accounts were not queued at the start: {}. An administrator "
            + "can ask for it with POST /mail/accounts/sync";
    public static final String NO_DOMAIN = "Organization {} has no mail domain";
    public static final String SYNCING = "Bringing the mail account of user {} in organization {} in line";
    public static final String SYNCED = "The mail account of user {} is in line: opened={}, blocked={}";
    public static final String ACCOUNT_OF_ANOTHER_USER =
            "User {} has the address of mail account {}, which was opened for somebody else; it is left alone";
    public static final String SKIPPED = "User {} gets no mail account in organization {}";
}
