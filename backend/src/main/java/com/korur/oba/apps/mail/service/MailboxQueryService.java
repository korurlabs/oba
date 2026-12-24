package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.time.ZoneId;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailDriveUpload;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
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
     * @param unreadOnly whether to leave out what was read
     * @param before the mail the page goes on after, or null for the newest mails
     * @param limit  the most mails of the page
     * @return the page, newest first; empty when the mailbox has no such folder
     * @throws NotFoundException NOT_PAGE_START_FOUND when the list no longer has the mail it should go on after
     */
    MailboxMessagePageResponse listMail(MailboxView view, String search, boolean unreadOnly, String before,
                                        int limit);

    /**
     * Reads one mail. It stays unread until it is marked as read.
     *
     * @param mailId           the mail
     * @param showRemoteImages whether to keep pictures on other servers, which tells those servers it was opened
     * @param timeZone         the user's time zone, which says whether they are free on the day of an invitation
     * @return the mail, its HTML filtered
     */
    MailboxMessageResponse getMail(String mailId, boolean showRemoteImages, ZoneId timeZone);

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
