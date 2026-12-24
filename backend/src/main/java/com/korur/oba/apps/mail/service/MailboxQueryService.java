package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailDriveUpload;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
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
     * Reads one mail. It stays unread until it is marked as read.
     *
     * @param mailId           the mail
     * @param showRemoteImages whether to keep pictures on other servers, which tells those servers it was opened
     * @return the mail, its HTML filtered
     */
    MailboxMessageResponse getMail(String mailId, boolean showRemoteImages);

    /**
     * Opens a file of a mail.
     *
     * @param mailId       the mail
     * @param attachmentId the file, as the mail names it
     * @return the file, which the caller closes
     */
    MailFile openAttachment(String mailId, String attachmentId);

    /**
     * Describes a file of a mail for Drive, which fetches it while it stores it.
     *
     * @param mailId       the mail
     * @param attachmentId the file
     * @return the file, not fetched yet
     * @throws NotFoundException   NOT_ATTACHMENT_FOUND when the mail has no such file
     * @throws ValidationException when the file is over the limit
     */
    MailDriveUpload describeAttachment(String mailId, String attachmentId);

    /**
     * Counts the mail of the user's own folders.
     *
     * @return the unread mail of the inbox and all mail of the other folders; 0 for a folder the mailbox lacks
     */
    MailboxCountsResponse countMail();
}
