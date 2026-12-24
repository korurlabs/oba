package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxWriteServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.helper.MailChangeHelper;
import com.korur.oba.apps.mail.helper.MailComposeHelper;
import com.korur.oba.apps.mail.helper.MailFileNameHelper;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailUndoTokenHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.service.MailboxWriteService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartFileClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Writes and sends mail on the mail server. There is no transaction: Oba's database holds nothing of it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class MailboxWriteServiceImpl implements MailboxWriteService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxWriteServiceImpl.class);

    private final MailboxAccessHelper mailboxAccessHelper;
    private final MailLocator mailLocator;
    private final MailChangeHelper mailChangeHelper;
    private final MailComposeHelper mailComposeHelper;
    private final MailUndoTokenHelper mailUndoTokenHelper;
    private final MailboxValidator mailboxValidator;
    private final StalwartMailClient stalwartMailClient;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final StalwartFileClient stalwartFileClient;
    private final LoggingService loggingService;

    @Override
    public MailboxDraftResponse saveDraft(MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.DRAFT_SAVING,
                request.draftId());
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        MailFolders folders = readOwnFolders(mailboxes);
        // The draft it continues, which must be one
        List<FoundMail> earlierDrafts = findEarlierDraft(mailboxes, request.draftId());
        // Save the new text first, so a failure never loses the old one
        StalwartIdentity sender = mailComposeHelper.findSender(mailboxes, request.from());
        String draftsId = findFolder(mailboxes, folders, MailboxFolder.DRAFTS.getRole());
        String trashId = findFolder(mailboxes, folders, MailboxConstant.ROLE_TRASH);
        String emailId = stalwartSubmissionClient.createEmail(mailboxes.accessToken(), mailboxes.ownAccountId(),
                mailComposeHelper.buildMail(request, sender, draftsId));
        String draftId = toOwnMailId(mailboxes, emailId);
        // The undo throws the new draft away and brings the old one back
        List<MailRestore> restores = new ArrayList<>();
        restores.add(new MailRestore(draftId, List.of(trashId), draftsId, Map.of()));
        restores.addAll(discard(mailboxes, earlierDrafts));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.DRAFT_SAVED, draftId);
        return new MailboxDraftResponse(draftId, mailUndoTokenHelper.write(new MailUndo(null, null, restores)));
    }

    @Override
    public MailboxChangeResponse sendMail(MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.MAIL_SENDING,
                request.from());
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        MailFolders folders = readOwnFolders(mailboxes);
        List<FoundMail> earlierDrafts = findEarlierDraft(mailboxes, request.draftId());
        StalwartIdentity sender = mailComposeHelper.findSender(mailboxes, request.from());
        String draftsId = findFolder(mailboxes, folders, MailboxFolder.DRAFTS.getRole());
        String sentId = findFolder(mailboxes, folders, MailboxFolder.SENT.getRole());
        // Hand it over to be sent
        StalwartSentEmail sent = send(mailboxes, folders,
                mailComposeHelper.buildMail(request, sender, draftsId), sender, sentId);
        // The draft it came from is no longer needed
        followUp(earlierDrafts, () -> discard(mailboxes, earlierDrafts));
        // The undo makes it a draft again
        MailRestore backToDrafts = new MailRestore(toOwnMailId(mailboxes, sent.emailId()), List.of(draftsId), sentId,
                Map.of(MailboxConstant.KEYWORD_DRAFT, true));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.MAIL_SENT, sent.emailId());
        return toResponse(new MailUndo(sent.submissionId(), null, List.of(backToDrafts)));
    }

    @Override
    public MailboxChangeResponse replyToMail(String mailId, MailboxReplyRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.REPLY_SENDING, mailId);
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        MailFolders folders = readOwnFolders(mailboxes);
        // A mail to info is answered from info
        StalwartIdentity sender = mailComposeHelper.findSender(mailboxes, mail.location().mailbox());
        String draftsId = findFolder(mailboxes, folders, MailboxFolder.DRAFTS.getRole());
        String sentId = findFolder(mailboxes, folders, MailboxFolder.SENT.getRole());
        String trashId = findFolder(mailboxes, folders, MailboxConstant.ROLE_TRASH);
        // Hand it over to be sent
        StalwartSentEmail sent = send(mailboxes, folders, mailComposeHelper.buildReply(request, mail.email(),
                mail.folder() == MailboxFolder.SENT, sender, draftsId), sender, sentId);
        // The undo throws the reply away and leaves the mail unanswered
        List<MailRestore> restores = new ArrayList<>();
        restores.add(new MailRestore(toOwnMailId(mailboxes, sent.emailId()), List.of(trashId), sentId, Map.of()));
        followUp(List.of(mail), () -> restores.add(mailChangeHelper.mark(mailboxes, mail,
                Map.of(MailboxConstant.KEYWORD_ANSWERED, true))));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.REPLY_SENT, sent.emailId(),
                mailId);
        return toResponse(new MailUndo(sent.submissionId(), null, restores));
    }

    @Override
    public MailboxAttachmentResponse uploadFile(MultipartFile file) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.FILE_UPLOADING,
                file.getSize());
        // Refused before the mail server is asked
        mailboxValidator.ensureFileSize(file.getSize());
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The type is only passed on to the recipient; Oba never acts on it
        String contentType = selectContentType(file);
        String fileId = stalwartFileClient.uploadFile(mailboxes.accessToken(), mailboxes.ownAccountId(),
                MediaType.parseMediaType(contentType), file.getResource());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.FILE_UPLOADED, fileId);
        return new MailboxAttachmentResponse(fileId, MailFileNameHelper.clean(file.getOriginalFilename()), contentType,
                file.getSize());
    }

    private MailFolders readOwnFolders(OpenMailboxes mailboxes) {
        return new MailFolders(stalwartMailClient.listMailboxes(mailboxes.accessToken(), mailboxes.ownAccountId()));
    }

    private String findFolder(OpenMailboxes mailboxes, MailFolders folders, String role) {
        return mailChangeHelper.findOrCreateFolder(mailboxes, mailboxes.ownAccountId(), folders, role);
    }

    private List<FoundMail> findEarlierDraft(OpenMailboxes mailboxes, String draftId) {
        if (draftId == null) {
            return List.of();
        }
        FoundMail draft = mailLocator.find(mailboxes, draftId);
        mailboxValidator.ensureOwnDraft(draft);
        return List.of(draft);
    }

    private List<MailRestore> discard(OpenMailboxes mailboxes, List<FoundMail> mails) {
        List<MailRestore> restores = new ArrayList<>();
        for (FoundMail mail : mails) {
            restores.add(mailChangeHelper.move(mailboxes, mail, MailboxConstant.ROLE_TRASH));
        }
        return restores;
    }

    private StalwartSentEmail send(OpenMailboxes mailboxes, MailFolders folders, StalwartNewEmail email,
                                   StalwartIdentity sender, String sentFolderId) {
        mailboxValidator.ensureRecipients(email.to());
        StalwartSentEmail sent = stalwartSubmissionClient.sendEmail(mailboxes.accessToken(), mailboxes.ownAccountId(),
                email, sender, sentFolderId, MailboxConstant.SEND_HOLD_SECONDS);
        if (sent.submissionId() == null) {
            // The user still has the text on screen, so the copy that was not sent would only be in the way
            MailLocation copy = new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(), sent.emailId());
            mailChangeHelper.discard(mailboxes, copy, folders);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.MAIL_NOT_SENT,
                    sent.emailId());
            throw new ValidationException(ExceptionDomainMailError.VAL_MAIL_NOT_SENT);
        }
        return sent;
    }

    private void followUp(List<FoundMail> mails, Runnable update) {
        try {
            update.run();
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the mail is sent; an error here would make the user send it a second time.
            // What is left behind is visible: a draft that stays, or a mail that still counts as unanswered.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.FOLLOW_UP_FAILED, mails,
                    exception.getClass().getSimpleName());
        }
    }

    private String toOwnMailId(OpenMailboxes mailboxes, String emailId) {
        return new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(), emailId).toMailId();
    }

    private MailboxChangeResponse toResponse(MailUndo undo) {
        return new MailboxChangeResponse(mailUndoTokenHelper.write(undo));
    }

    private String selectContentType(MultipartFile file) {
        String contentType = file.getContentType();
        if (contentType != null && MailboxConstant.CONTENT_TYPE.matcher(contentType).matches()) {
            return contentType;
        }
        return MailboxConstant.TYPE_UNKNOWN;
    }
}
