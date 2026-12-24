package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxView;

/**
 * Reads the signed-in user's mail from the mail server. Nothing of it is stored in Oba.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface MailboxQueryService {

    /**
     * Lists the newest mails of a folder or of a shared inbox.
     *
     * @param view   what to show
     * @param search words to find in names and text, or null for every mail
     * @return at most 100 mails, newest first; none when the mailbox has no such folder
     */
    List<MailboxMessageSummaryResponse> listMail(MailboxView view, String search);

    /**
     * Counts the mail of the user's own folders.
     *
     * @return the unread mail of the inbox and all mail of the other folders; 0 for a folder the mailbox lacks
     */
    MailboxCountsResponse countMail();
}
