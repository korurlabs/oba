package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.file.Path;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.drive.document.service.DocumentService;
import com.korur.oba.apps.mail.constant.service.MailboxDriveServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailDriveUpload;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxDriveResponse;
import com.korur.oba.apps.mail.helper.MailTemporaryFileHelper;
import com.korur.oba.apps.mail.helper.MailTransferLimiter;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxDriveMapper;
import com.korur.oba.apps.mail.service.MailboxDriveService;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Hands a file of a mail to Drive as an upload of the same user, so Drive's own rules decide.
 *
 * There is no @Transactional on purpose: fetching and storing the file can take long, and Drive opens its own
 * transaction for the document.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-26
 */
@Service
@RequiredArgsConstructor
public class MailboxDriveServiceImpl implements MailboxDriveService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxDriveServiceImpl.class);

    private final MailboxAccessHelper mailboxAccessHelper;
    private final MailboxQueryService mailboxQueryService;
    private final MailTransferLimiter mailTransferLimiter;
    private final MailTemporaryFileHelper mailTemporaryFileHelper;
    private final DocumentService documentService;
    private final MailboxDriveMapper mailboxDriveMapper;
    private final LoggingService loggingService;

    @Override
    public MailboxDriveResponse saveAttachment(UUID organizationId, User user, String mailId, String attachmentId,
                                               UUID folderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxDriveServiceLogConstant.FILE_SAVING, mailId);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // What Drive refuses is never fetched
        documentService.verifyUploadAccess(organizationId, user, folderId);
        // The file is one of the user's own mails and within the limit
        DocumentDetailResponse document = store(organizationId, user, mailboxes.ownAccountId(), mailId, attachmentId,
                folderId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxDriveServiceLogConstant.FILE_SAVED, mailId,
                document.id());
        return mailboxDriveMapper.toResponse(document);
    }

    private DocumentDetailResponse store(UUID organizationId, User user, String accountId, String mailId,
                                         String attachmentId, UUID folderId) {
        // Only a few files at a time are fetched and lie on the disk
        try (MailTransferLimiter.Turn turn = mailTransferLimiter.enterUpload(accountId)) {
            Path copy = mailTemporaryFileHelper.create();
            try {
                // Whole before Drive starts, so its storage never retries or answers for the mail server
                MailDriveUpload upload = mailTemporaryFileHelper.copy(
                        mailboxQueryService.openAttachment(mailId, attachmentId), copy);
                return documentService.upload(organizationId, user, folderId, null, upload);
            } finally {
                mailTemporaryFileHelper.delete(copy);
            }
        }
    }
}
