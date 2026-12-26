package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import com.korur.oba.apps.mail.helper.MailChangeHelper;
import com.korur.oba.apps.mail.helper.MailInvitationHelper;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailUndoTokenHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.service.MailboxChangeService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.constant.StalwartMailConstant;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Changes mail on the mail server.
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
public class MailboxChangeServiceImpl implements MailboxChangeService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxChangeServiceImpl.class);

    private final MailboxAccessHelper mailboxAccessHelper;
    private final MailLocator mailLocator;
    private final MailChangeHelper mailChangeHelper;
    private final MailInvitationHelper mailInvitationHelper;
    private final MailUndoTokenHelper mailUndoTokenHelper;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final MailboxValidator mailboxValidator;
    private final MailboxMapper mailboxMapper;
    private final LoggingService loggingService;

    @Override
    public MailboxChangeResponse moveMail(String mailId, MailboxFolder folder) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVING, mailId,
                folder);
        // Drafts, Sent and the trash take no mail
        mailboxValidator.ensureMoveTarget(folder);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // A blocked mail in the trash goes back to Blocked first
        MailboxFolder target = selectTarget(mail, folder);
        // Move it, and remember where it was
        MailRestore restore = mailChangeHelper.move(mailboxes, mail, target.getRole());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVED, mailId,
                target);
        // What puts it back goes along with the answer
        return toResponse(restore);
    }

    @Override
    public MailboxChangeResponse deleteMail(String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVING, mailId,
                MailboxConstant.ROLE_TRASH);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // One that is in the trash stays there
        mailboxValidator.ensureNotDeleted(mail);
        // Only the trash can be undone; the server never brings back a mail it destroyed
        MailRestore restore = mailChangeHelper.move(mailboxes, mail, MailboxConstant.ROLE_TRASH);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MOVED, mailId,
                MailboxConstant.ROLE_TRASH);
        // What puts it back goes along with the answer
        return toResponse(restore);
    }

    @Override
    public MailboxChangeResponse markRead(String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MARKING_READ, mailId);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // Mark it, and remember whether it was read before
        MailRestore restore = mailChangeHelper.mark(mailboxes, mail, Map.of(StalwartMailConstant.KEYWORD_SEEN, true));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.MAIL_MARKED_READ, mailId);
        // What puts it back goes along with the answer
        return toResponse(restore);
    }

    @Override
    public MailboxChangeResponse answerInvitation(String mailId, MailboxInvitationAnswer answer) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.INVITATION_ANSWERING,
                mailId, answer);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // The invitation in it, which must be one to this user
        MailInvitation invitation = mailboxValidator.ensureInvitation(mailInvitationHelper.find(mailboxes, mail),
                mail);
        // Answer it in the calendar, which tells the organizer
        EventAnswer earlierAnswer = mailInvitationHelper.answer(mailboxes, invitation, answer.getValue());
        // The mark of this answer, and the end of the other one
        Map<String, Boolean> marks = selectMarks(answer);
        // The mail shows the answer and no longer asks
        List<MailRestore> restores = markInvitation(mailboxes, mail, marks);
        // The undo gives the earlier answer again and takes the mark away
        String undoToken = mailUndoTokenHelper.write(new MailUndo(null, earlierAnswer, restores));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.INVITATION_ANSWERED,
                mailId, answer);
        return mailboxMapper.toChangeResponse(undoToken);
    }

    @Override
    public void undoChange(String undoToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.CHANGE_UNDOING);
        // What the change was
        MailUndo undo = mailUndoTokenHelper.read(undoToken);
        // Undoing needs the same mailboxes open as the change did
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // A refused undo must leave a sending and an answer as they were, so this comes first
        ensureRestorable(mailboxes, undo);
        // A mail that was sent is called back first; once it has left there is nothing to undo
        cancelSending(mailboxes, undo);
        // The organizer hears the answer the user gave before
        restoreAnswer(mailboxes, undo);
        // Each mail goes back to where it was, also when another one cannot
        boolean isAllRestored = restoreMails(mailboxes, undo);
        // The user learns that a mail stayed behind, and whether it was sent
        mailboxValidator.ensureAllRestored(isAllRestored, undo.submissionId());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxChangeServiceLogConstant.CHANGE_UNDONE,
                undo.restores().size());
    }

    private MailboxFolder selectTarget(FoundMail mail, MailboxFolder folder) {
        // Only in Blocked the user can decide to let it through
        if (mail.folder() == MailboxFolder.TRASH && mail.isBlocked()) {
            return MailboxFolder.BLOCKED;
        }
        return folder;
    }

    private MailboxChangeResponse toResponse(MailRestore restore) {
        return mailboxMapper.toChangeResponse(mailUndoTokenHelper.write(new MailUndo(null, null, List.of(restore))));
    }

    private void ensureRestorable(OpenMailboxes mailboxes, MailUndo undo) {
        // Otherwise nothing happens before the mails go back, and that checks each of them itself
        if (undo.submissionId() == null && undo.earlierAnswer() == null) {
            return;
        }
        // One that cannot go back keeps the whole undo from starting
        for (MailRestore restore : undo.restores()) {
            mailChangeHelper.ensureRestorable(mailboxes, restore);
        }
    }

    private void cancelSending(OpenMailboxes mailboxes, MailUndo undo) {
        // Most changes sent nothing
        if (undo.submissionId() == null) {
            return;
        }
        boolean isInTime = stalwartSubmissionClient.cancelSending(mailboxes.accessToken(), mailboxes.ownAccountId(),
                undo.submissionId());
        mailboxValidator.ensureCanceled(isInTime, undo.submissionId());
    }

    private List<MailRestore> markInvitation(OpenMailboxes mailboxes, FoundMail mail, Map<String, Boolean> marks) {
        try {
            return List.of(mailChangeHelper.mark(mailboxes, mail, marks));
        } catch (NotFoundException exception) {
            // rule-10-no-op -- reason: somebody deleted the mail meanwhile, so nothing is left to mark or to undo.
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.ANSWERED_MAIL_GONE,
                    mail.location().toMailId());
            return List.of();
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the organizer has the answer, and an error here would tell the user otherwise.
            // The user sees that the mail still asks, and the undo still takes the answer back.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.ANSWERED_MAIL_NOT_MARKED,
                    mail.location().toMailId(), exception.getClass().getSimpleName());
            return List.of();
        }
    }

    private Map<String, Boolean> selectMarks(MailboxInvitationAnswer answer) {
        Map<String, Boolean> marks = new HashMap<>();
        // The mark of the other answer goes, so the mail shows one
        for (MailboxInvitationAnswer possible : MailboxInvitationAnswer.values()) {
            marks.put(possible.getKeyword(), possible == answer);
        }
        return marks;
    }

    private void restoreAnswer(OpenMailboxes mailboxes, MailUndo undo) {
        // Most changes answered nothing
        if (undo.earlierAnswer() != null) {
            mailInvitationHelper.restore(mailboxes, undo.earlierAnswer());
        }
    }

    private boolean restoreMails(OpenMailboxes mailboxes, MailUndo undo) {
        boolean isAllRestored = true;
        // A change may have touched more than one mail. A failure of the server ends it at once: the next mail would
        // meet the same one, and the same undo can be sent again
        for (MailRestore restore : undo.restores()) {
            try {
                mailChangeHelper.restore(mailboxes, restore);
            } catch (NotFoundException exception) {
                // Somebody moved or deleted this one meanwhile, which is no reason to leave the others where they are
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.MAIL_NOT_RESTORED,
                        restore.mailId(), undo.submissionId());
                // The organizer has the earlier answer again, and a mail that is gone has no mark to lose
                isAllRestored = isAllRestored && undo.earlierAnswer() != null;
            }
        }
        return isAllRestored;
    }
}
