package com.korur.oba.apps.mail.service;

// 1. Framework-level
import org.springframework.web.multipart.MultipartFile;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;

/**
 * Writes and sends mail as the signed-in user. Everything is kept in the user's own mailbox, also when it is sent
 * from a shared address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface MailboxWriteService {

    /**
     * Saves a draft, in place of the one it continues.
     *
     * @param request what the user wrote
     * @return the draft's id and the token that undoes the save
     */
    MailboxDraftResponse saveDraft(MailboxWriteRequest request);

    /**
     * Sends a mail. It leaves after a short time in which it can be undone; the undo makes it a draft again.
     *
     * @param request what the user wrote
     * @return whether it was sent, the token that undoes it, and the addresses that did not get it
     */
    MailboxSentResponse sendMail(MailboxWriteRequest request);

    /**
     * Replies to a mail from the mailbox it arrived in, or was sent from.
     *
     * @param mailId  the mail
     * @param request what the user wrote
     * @return whether it was sent, the token that undoes it, and the addresses that did not get it
     */
    MailboxSentResponse replyToMail(String mailId, MailboxReplyRequest request);

    /**
     * Uploads a file, to attach it to a mail.
     *
     * @param file the file, or null when the request had none
     * @return the file as an attachment
     */
    MailboxAttachmentResponse uploadFile(MultipartFile file);
}
