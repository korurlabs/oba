package com.korur.oba.apps.mail.dto.internal;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.util.MailBlockUtil;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;

/**
 * A mail of the user, found by the id the web app sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param location where it is
 * @param folder   the folder it is shown in
 * @param folders  every folder of its mailbox
 * @param email    the mail without its text
 */
public record FoundMail(MailLocation location, MailboxFolder folder, MailFolders folders, StalwartEmail email) {

    /**
     * Tells whether the user's side sent the mail, so an answer goes to its recipient again.
     */
    public boolean isSent() {
        return folder == MailboxFolder.SENT;
    }

    /**
     * Tells whether the mail is in Blocked, or was when it was deleted.
     *
     * @return whether its HTML and its files are kept from the user
     */
    public boolean isBlocked() {
        return MailBlockUtil.isBlocked(folder, email);
    }

    /**
     * Names the mail by its id, so its text cannot reach a log.
     */
    @Override
    public String toString() {
        return location.toMailId();
    }
}
