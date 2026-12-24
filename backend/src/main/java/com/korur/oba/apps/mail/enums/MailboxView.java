package com.korur.oba.apps.mail.enums;

/**
 * What a mail list can show: a folder of the user's own mailbox, or the inbox of a shared one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum MailboxView {

    INBOX(MailboxKey.OWN, MailboxFolder.INBOX),
    LATER(MailboxKey.OWN, MailboxFolder.LATER),
    DRAFTS(MailboxKey.OWN, MailboxFolder.DRAFTS),
    SENT(MailboxKey.OWN, MailboxFolder.SENT),
    ARCHIVE(MailboxKey.OWN, MailboxFolder.ARCHIVE),
    BLOCKED(MailboxKey.OWN, MailboxFolder.BLOCKED),
    TRASH(MailboxKey.OWN, MailboxFolder.TRASH),
    INFO(MailboxKey.INFO, MailboxFolder.INBOX),
    SALES(MailboxKey.SALES, MailboxFolder.INBOX);

    private final MailboxKey mailbox;
    private final MailboxFolder folder;

    MailboxView(MailboxKey mailbox, MailboxFolder folder) {
        this.mailbox = mailbox;
        this.folder = folder;
    }

    public MailboxKey getMailbox() {
        return mailbox;
    }

    public MailboxFolder getFolder() {
        return folder;
    }
}
