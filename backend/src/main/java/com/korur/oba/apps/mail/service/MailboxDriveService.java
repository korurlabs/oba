package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxDriveResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Saves files of mails in Drive, where the organization can open them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface MailboxDriveService {

    /**
     * Saves a file of a mail in Drive. The user needs Drive for it, as for any upload there.
     *
     * @param organizationId the organization whose library gets it
     * @param user           the signed-in user
     * @param mailId         the mail
     * @param attachmentId   the file
     * @param folderId       the folder, or null for the root of the library
     * @return the document it became
     */
    MailboxDriveResponse saveAttachment(UUID organizationId, User user, String mailId, String attachmentId,
                                        UUID folderId);
}
