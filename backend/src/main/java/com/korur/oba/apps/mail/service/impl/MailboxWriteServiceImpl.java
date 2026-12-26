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
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxWriteServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRecipients;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.helper.MailChangeHelper;
import com.korur.oba.apps.mail.helper.MailComposeHelper;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailSendHelper;
import com.korur.oba.apps.mail.helper.MailTransferLimiter;
import com.korur.oba.apps.mail.helper.MailUndoTokenHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.service.MailboxWriteService;
import com.korur.oba.apps.mail.util.MailDirectionUtil;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartFileClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.constant.StalwartMailConstant;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Writes and sends mail on the mail server.
 *
 * It runs outside any transaction on purpose: Oba's database holds nothing of it, and a transaction would hold a
 * database connection for as long as the mail server takes.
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
    private final MailSendHelper mailSendHelper;
    private final MailTransferLimiter mailTransferLimiter;
    private final MailUndoTokenHelper mailUndoTokenHelper;
    private final MailboxValidator mailboxValidator;
    private final MailboxMapper mailboxMapper;
    private final StalwartMailClient stalwartMailClient;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final StalwartFileClient stalwartFileClient;
    private final LoggingService loggingService;

    @Override
    public MailboxDraftResponse saveDraft(MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.DRAFT_SAVING,
                request.draftId());
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The draft it continues, which must be one
        Optional<FoundMail> earlierDraft = mailLocator.findDraft(mailboxes, request.draftId());
        // Only an address the user may send from
        StalwartIdentity sender = mailComposeHelper.findSender(mailboxes, request.from());
        // The folders of the user's own mailbox
        MailFolders folders = readOwnFolders(mailboxes);
        // Where the draft goes
        String draftsId = findFolder(mailboxes, folders, MailboxFolder.DRAFTS.getRole());
        // Where the undo puts it
        String trashId = findFolder(mailboxes, folders, MailboxConstant.ROLE_TRASH);
        // Save the new text first, so a failure never loses the old one
        String emailId = createDraft(mailboxes, mailComposeHelper.buildMail(request, null, sender, draftsId));
        // The id the web app goes on with
        String draftId = buildOwnMailId(mailboxes, emailId);
        // The undo throws the new draft away
        List<MailRestore> restores = new ArrayList<>(List.of(new MailRestore(draftId, List.of(trashId), draftsId,
                Map.of())));
        // The old draft leaves, and the undo brings it back
        restores.addAll(discard(mailboxes, earlierDraft));
        // The token that does both
        String undoToken = mailUndoTokenHelper.write(new MailUndo(null, null, restores));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.DRAFT_SAVED, draftId);
        // What the web app goes on with
        return mailboxMapper.toDraftResponse(draftId, undoToken);
    }

    @Override
    public MailboxSentResponse sendMail(MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.MAIL_SENDING,
                request.from());
        // Without an id of its own the mail could be sent twice
        mailboxValidator.ensureSendId(request.sendId());
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // Only an address the user may send from
        StalwartIdentity sender = mailComposeHelper.findSender(mailboxes, request.from());
        // The folders of the user's own mailbox
        MailFolders folders = readOwnFolders(mailboxes);
        // It starts as a draft
        String draftsId = findFolder(mailboxes, folders, MailboxFolder.DRAFTS.getRole());
        // It moves there once the server takes it
        String sentId = findFolder(mailboxes, folders, MailboxFolder.SENT.getRole());
        // Hand it over to be sent
        SentMail sent = mailSendHelper.send(mailboxes, folders,
                mailComposeHelper.buildMail(request, request.sendId(), sender, draftsId), sender, sentId);
        // Once it is sent the draft it came from is no longer needed
        discardDraft(mailboxes, sent, request.draftId());
        // The undo makes it a draft again
        MailRestore backToDrafts = new MailRestore(buildOwnMailId(mailboxes, sent.emailId()), List.of(draftsId), sentId,
                Map.of(StalwartMailConstant.KEYWORD_DRAFT, true));
        // The token that calls it back first
        String undoToken = writeUndo(sent, List.of(backToDrafts));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.MAIL_SENT, sent.emailId(),
                sent.outcome());
        // Whether it was sent, how to undo it, and who did not get it
        return mailboxMapper.toSentResponse(sent, undoToken);
    }

    @Override
    public MailboxSentResponse replyToMail(String mailId, MailboxReplyRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.REPLY_SENDING, mailId);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // A reply to a mail of the user's side goes to its recipient again
        boolean isOwnMail = MailDirectionUtil.isOutgoing(mailboxes, mail.location().mailbox(), mail.folder(),
                mail.email());
        // From info when the mail came to info or was sent from there
        StalwartIdentity sender = mailComposeHelper.findReplySender(mailboxes, mail, isOwnMail);
        // Whoever wrote it, or everybody it was for
        MailRecipients recipients = mailComposeHelper.findReplyRecipients(mailboxes, mail.email(), isOwnMail, sender,
                request.replyAll());
        // The reply is kept in the user's own mailbox, also when it is from info
        MailFolders folders = readOwnFolders(mailboxes);
        // It starts as a draft
        String draftsId = findFolder(mailboxes, folders, MailboxFolder.DRAFTS.getRole());
        // It moves there once the server takes it
        String sentId = findFolder(mailboxes, folders, MailboxFolder.SENT.getRole());
        // Where the undo puts it
        String trashId = findFolder(mailboxes, folders, MailboxConstant.ROLE_TRASH);
        // Hand it over to be sent
        SentMail sent = mailSendHelper.send(mailboxes, folders, mailComposeHelper.buildReply(request,
                mail.email(), recipients, sender, draftsId), sender, sentId);
        // The undo throws the reply away
        List<MailRestore> restores = new ArrayList<>(List.of(new MailRestore(buildOwnMailId(mailboxes, sent.emailId()),
                List.of(trashId), sentId, Map.of())));
        // Once it is sent the mail counts as answered, until the undo takes that back
        restores.addAll(markAnswered(mailboxes, sent, mail));
        // The token that does both
        String undoToken = writeUndo(sent, restores);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.REPLY_SENT, sent.emailId(),
                mailId, sent.outcome());
        // Whether it was sent, how to undo it, and who did not get it
        return mailboxMapper.toSentResponse(sent, undoToken);
    }

    @Override
    public MailboxAttachmentResponse uploadFile(MultipartFile file) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.FILE_UPLOADING);
        // A missing file or one over the limit is refused before the mail server is asked
        mailboxValidator.ensureUploadableFile(file);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The type is only passed on to the recipient; Oba never acts on it
        String contentType = MailFileNameUtil.cleanType(file.getContentType());
        // The mail server keeps it until a mail names it, or removes it after a while
        String fileId = passOn(mailboxes, contentType, file);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxWriteServiceLogConstant.FILE_UPLOADED, fileId,
                file.getSize());
        // What the web app adds to the mail
        return mailboxMapper.toAttachmentResponse(fileId, file.getOriginalFilename(), contentType, file.getSize());
    }

    private MailFolders readOwnFolders(OpenMailboxes mailboxes) {
        return new MailFolders(stalwartMailClient.listMailboxes(mailboxes.accessToken(), mailboxes.ownAccountId()));
    }

    private String createDraft(OpenMailboxes mailboxes, StalwartNewEmail email) {
        // The server reads the files of a mail into its memory to build it, so those wait for their turn
        try (MailTransferLimiter.Turn turn = mailTransferLimiter.enterMail(mailboxes.ownAccountId(), email)) {
            return stalwartSubmissionClient.createEmail(mailboxes.accessToken(), mailboxes.ownAccountId(), email);
        }
    }

    private String passOn(OpenMailboxes mailboxes, String contentType, MultipartFile file) {
        // The next file goes when this one arrived, or failed
        try (MailTransferLimiter.Turn turn = mailTransferLimiter.enterUpload(mailboxes.ownAccountId())) {
            return stalwartFileClient.uploadFile(mailboxes.accessToken(), mailboxes.ownAccountId(),
                    MediaType.parseMediaType(contentType), file.getResource());
        }
    }

    private String findFolder(OpenMailboxes mailboxes, MailFolders folders, String role) {
        return mailChangeHelper.findOrCreateFolder(mailboxes, mailboxes.ownAccountId(), folders, role);
    }

    private List<MailRestore> discard(OpenMailboxes mailboxes, Optional<FoundMail> draft) {
        // A new text has no earlier draft
        if (draft.isEmpty()) {
            return List.of();
        }
        return List.of(mailChangeHelper.move(mailboxes, draft.get(), MailboxConstant.ROLE_TRASH));
    }

    private void discardDraft(OpenMailboxes mailboxes, SentMail sent, String draftId) {
        // The user corrects the address and goes on with it
        if (!sent.isSent()) {
            return;
        }
        try {
            Optional<FoundMail> draft = mailLocator.findDraft(mailboxes, draftId);
            // A mail that was written in one go has none
            if (draft.isPresent()) {
                mailChangeHelper.move(mailboxes, draft.get(), MailboxConstant.ROLE_TRASH);
            }
        } catch (NotFoundException exception) {
            // rule-10-no-op -- reason: a request that is sent again finds it gone, because the first one moved it.
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.FOLLOW_UP_NOT_NEEDED,
                    draftId);
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the mail is sent, and an error here would make the user send it a second time.
            // The user sees the draft that stays.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.FOLLOW_UP_FAILED, draftId,
                    exception.getClass().getSimpleName());
        }
    }

    private List<MailRestore> markAnswered(OpenMailboxes mailboxes, SentMail sent, FoundMail mail) {
        // Nobody got a reply
        if (!sent.isSent()) {
            return List.of();
        }
        try {
            MailRestore restore = mailChangeHelper.mark(mailboxes, mail,
                    Map.of(MailboxConstant.KEYWORD_ANSWERED, true));
            // The mark is there already because of this reply, so the undo must not put it back
            if (sent.isByEarlierRequest()) {
                restore = new MailRestore(restore.mailId(), List.of(), null,
                        Map.of(MailboxConstant.KEYWORD_ANSWERED, false));
            }
            return List.of(restore);
        } catch (NotFoundException exception) {
            // rule-10-no-op -- reason: somebody deleted the mail meanwhile, so nothing is left to mark or to undo.
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.FOLLOW_UP_NOT_NEEDED,
                    mail.location().toMailId());
            return List.of();
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the reply is sent, and an error here would make the user send it a second time.
            // The user sees that the mail still counts as unanswered.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.FOLLOW_UP_FAILED,
                    mail.location().toMailId(), exception.getClass().getSimpleName());
            return List.of();
        }
    }

    private String buildOwnMailId(OpenMailboxes mailboxes, String emailId) {
        return new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(), emailId).toMailId();
    }

    private String writeUndo(SentMail sent, List<MailRestore> restores) {
        // It was not sent, or by an earlier request too long ago to call it back
        if (sent.submissionId() == null) {
            return null;
        }
        return mailUndoTokenHelper.write(new MailUndo(sent.submissionId(), null, restores));
    }
}
