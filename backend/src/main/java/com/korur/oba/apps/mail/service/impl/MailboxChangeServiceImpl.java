package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxChangeServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.helper.MailChangeHelper;
import com.korur.oba.apps.mail.helper.MailInvitationHelper;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailUndoTokenHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.service.MailboxChangeService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Changes mail on the mail server. There is no transaction: Oba's database holds nothing of it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class MailboxChangeServiceImpl implements MailboxChangeService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxChangeServiceImpl.class);

    private final MailboxAccessHelper mailboxAccessHelper;
    private final MailLocator mailLocator;
    private final MailChangeHelper mailChangeHelper;
    private final MailUndoTokenHelper mailUndoTokenHelper;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final MailInvitationHelper mailInvitationHelper;
    private final MailboxValidator mailboxValidator;
    private final LoggingService loggingService;

    @Override
    public MailboxChangeResponse moveMail(String mailId, MailboxFolder folder) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVING, mailId,
                folder);
        // Drafts and Sent take no mail
        mailboxValidator.ensureMoveTarget(folder);
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // A blocked mail leaves the bin for Blocked only, where the user can still decide to let it through
        MailboxFolder target = folder;
        if (mail.folder() == MailboxFolder.TRASH && mail.isBlocked()) {
            target = MailboxFolder.BLOCKED;
        }
        // Move it, and remember where it was
        MailRestore restore = mailChangeHelper.move(mailboxes, mail, target.getRole());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVED, mailId,
                target);
        return toResponse(restore);
    }

    @Override
    public MailboxChangeResponse deleteMail(String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVING, mailId,
                MailboxFolder.TRASH.getRole());
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        mailboxValidator.ensureNotDeleted(mail);
        // Only the trash can be undone; the server never brings back a mail it destroyed
        MailRestore restore = mailChangeHelper.move(mailboxes, mail, MailboxFolder.TRASH.getRole());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVED, mailId,
                MailboxFolder.TRASH.getRole());
        return toResponse(restore);
    }

    @Override
    public MailboxChangeResponse markRead(String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MARKING_READ, mailId);
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // Mark it, and remember whether it was read before
        MailRestore restore = mailChangeHelper.mark(mailboxes, mail, Map.of(MailboxConstant.KEYWORD_SEEN, true));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MARKED_READ, mailId);
        return toResponse(restore);
    }

    @Override
    public MailboxChangeResponse answerInvitation(String mailId, MailboxInvitationAnswer answer) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.INVITATION_ANSWERING,
                mailId);
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        MailInvitation invitation = findInvitation(mailboxes, mail);
        // Answer it in the calendar, and mark the mail so that it no longer asks
        EventAnswer earlierAnswer = mailInvitationHelper.answer(mailboxes, invitation, answer.getValue());
        MailRestore restore = mailChangeHelper.mark(mailboxes, mail, selectMarks(answer));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.INVITATION_ANSWERED,
                mailId, answer);
        return new MailboxChangeResponse(mailUndoTokenHelper.write(
                new MailUndo(null, earlierAnswer, List.of(restore))));
    }

    @Override
    public void undoChange(String undoToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.CHANGE_UNDOING);
        // What the change was
        MailUndo undo = mailUndoTokenHelper.read(undoToken);
        // Undoing needs the same mailboxes open as the change did
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // A mail that was sent is called back first; once it has left there is nothing to undo
        cancelSending(mailboxes, undo);
        restoreAnswer(mailboxes, undo);
        restoreMails(mailboxes, undo);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.CHANGE_UNDONE,
                undo.restores().size());
    }

    private MailboxChangeResponse toResponse(MailRestore restore) {
        return new MailboxChangeResponse(mailUndoTokenHelper.write(new MailUndo(null, null, List.of(restore))));
    }

    private void cancelSending(OpenMailboxes mailboxes, MailUndo undo) {
        if (undo.submissionId() == null) {
            return;
        }
        boolean isInTime = stalwartSubmissionClient.cancelSending(mailboxes.accessToken(), mailboxes.ownAccountId(),
                undo.submissionId());
        if (!isInTime) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.SENDING_NOT_CANCELED,
                    undo.submissionId());
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
    }

    private MailInvitation findInvitation(OpenMailboxes mailboxes, FoundMail mail) {
        Optional<MailInvitation> invitation = mailInvitationHelper.find(mailboxes, mail);
        if (invitation.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.INVITATION_NOT_FOUND);
            throw new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
        }
        return invitation.get();
    }

    private Map<String, Boolean> selectMarks(MailboxInvitationAnswer answer) {
        Map<String, Boolean> marks = new HashMap<>();
        for (MailboxInvitationAnswer possible : MailboxInvitationAnswer.values()) {
            marks.put(possible.getKeyword(), possible == answer);
        }
        return marks;
    }

    private void restoreAnswer(OpenMailboxes mailboxes, MailUndo undo) {
        if (undo.earlierAnswer() != null) {
            mailInvitationHelper.restore(mailboxes, undo.earlierAnswer());
        }
    }

    private void restoreMails(OpenMailboxes mailboxes, MailUndo undo) {
        for (MailRestore restore : undo.restores()) {
            mailChangeHelper.restore(mailboxes, restore);
        }
    }
}
