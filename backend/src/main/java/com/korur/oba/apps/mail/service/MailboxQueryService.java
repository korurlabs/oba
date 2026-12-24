package com.korur.oba.apps.mail.service;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;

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
     * Counts the mail of the user's own folders.
     *
     * @return the unread mail of the inbox and all mail of the other folders; 0 for a folder the mailbox lacks
     */
    MailboxCountsResponse countMail();
}
