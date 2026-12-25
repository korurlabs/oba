package com.korur.oba.apps.mail.service;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;

/**
 * Changes the signed-in user's mail. Every change answers with a token that undoes it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface MailboxChangeService {

    /**
     * Moves a mail to another folder of its mailbox.
     *
     * @param mailId the mail
     * @param folder the folder
     * @return the token that undoes it
     */
    MailboxChangeResponse moveMail(String mailId, MailboxFolder folder);

    /**
     * Deletes a mail: it goes to the trash, which the mail server empties after its own period.
     *
     * @param mailId the mail
     * @return the token that undoes it
     */
    MailboxChangeResponse deleteMail(String mailId);

    /**
     * Marks a mail as read.
     *
     * @param mailId the mail
     * @return the token that undoes it
     */
    MailboxChangeResponse markRead(String mailId);

    /**
     * Undoes a change.
     *
     * @param undoToken the token the change answered with
     */
    void undoChange(String undoToken);
}
