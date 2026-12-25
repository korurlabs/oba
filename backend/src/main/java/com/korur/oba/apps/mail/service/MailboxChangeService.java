package com.korur.oba.apps.mail.service;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;

/**
 * Changes the signed-in user's mail. Every change answers with a token that undoes it. It is named for the change and
 * not for the whole mailbox because it only touches mails that are there, and writes to the mail server;
 * {@link MailboxQueryService} only reads, and writing a new mail is not a change that this token could undo.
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
     * Answers the invitation in a mail. The organizer is told, and told again when it is undone.
     *
     * @param mailId the mail
     * @param answer the answer
     * @return the token that undoes it
     */
    MailboxChangeResponse answerInvitation(String mailId, MailboxInvitationAnswer answer);

    /**
     * Undoes a change.
     *
     * @param undoToken the token the change answered with
     */
    void undoChange(String undoToken);
}
