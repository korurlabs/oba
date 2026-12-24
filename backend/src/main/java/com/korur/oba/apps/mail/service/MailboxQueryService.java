package com.korur.oba.apps.mail.service;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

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
     * Lists a page of the mails of a folder or of a shared inbox.
     *
     * @param view   what to show
     * @param search words to find in names and text, or null for every mail
     * @param before the mail the page goes on after, or null for the newest mails
     * @param limit  the most mails of the page
     * @return the page, newest first; empty when the mailbox has no such folder
     * @throws NotFoundException NOT_PAGE_START_FOUND when the list no longer has the mail it should go on after
     */
    MailboxMessagePageResponse listMail(MailboxView view, String search, String before, int limit);

    /**
     * Counts the mail of the user's own folders.
     *
     * @return the unread mail of the inbox and all mail of the other folders; 0 for a folder the mailbox lacks
     */
    MailboxCountsResponse countMail();
}
