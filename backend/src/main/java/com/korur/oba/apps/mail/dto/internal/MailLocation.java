package com.korur.oba.apps.mail.dto.internal;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxKey;

/**
 * Where a mail is: its mailbox and its id there. The web app knows it as one id, such as own.eaaaaab. That id names
 * the mailbox by its key and never by the mail server's account, so it can only mean one of the caller's own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param mailbox   the mailbox
 * @param accountId the mail server's account of the mailbox
 * @param emailId   the mail's id in that mailbox
 */
public record MailLocation(MailboxKey mailbox, String accountId, String emailId) {

    public static final String SEPARATOR = ".";

    /**
     * Writes the id the web app gets.
     *
     * @return the id
     */
    public String toMailId() {
        return mailbox.getValue() + SEPARATOR + emailId;
    }

    /**
     * Reads the mail server's id of a mail out of the one the web app sent.
     *
     * @param mailId the id the web app got
     * @return the mail's id in its mailbox
     */
    public static String readEmailId(String mailId) {
        return mailId.substring(mailId.indexOf(SEPARATOR) + 1);
    }
}
