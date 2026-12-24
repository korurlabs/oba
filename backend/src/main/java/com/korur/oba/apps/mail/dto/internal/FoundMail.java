package com.korur.oba.apps.mail.dto.internal;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.helper.MailBlockHelper;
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
 * @param email    the mail with its text, unfiltered
 */
public record FoundMail(MailLocation location, MailboxFolder folder, MailFolders folders, StalwartEmail email) {

    /**
     * Tells whether the mail is in Blocked, or was when it was deleted.
     *
     * @return whether its HTML and its files are kept from the user
     */
    public boolean isBlocked() {
        return MailBlockHelper.isBlocked(folder, email);
    }

    /**
     * Names the mail by its id, so its text cannot reach a log.
     */
    @Override
    public String toString() {
        return location.toMailId();
    }
}
