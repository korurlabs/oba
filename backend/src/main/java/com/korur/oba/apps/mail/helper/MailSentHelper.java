package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.EarlierSending;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartRecentEmails;
import com.korur.oba.connect.stalwart.dto.StalwartRefusedRecipient;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSubmission;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Finds out what became of a mail that was handed over to the mail server, and stops one that not everybody can get.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-26
 */
@Component
@RequiredArgsConstructor
public class MailSentHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailSentHelper.class);

    private final MailChangeHelper mailChangeHelper;
    private final MailboxValidator mailboxValidator;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final LoggingService loggingService;
    private final Clock clock;

    /**
     * Finds the mail an earlier request with the same id sent. A copy in Sent that was called back leaves it.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param folders   the folders of the user's own mailbox
     * @param email     the mail that is to be sent now
     * @param sentId    the folder sent mail is in
     * @return the mail that was sent if one was, the copies that were not, and the state of the mailbox
     * @throws StalwartOutcomeUnknownException when the server fails, so nobody knows
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when an earlier request may still be sending it
     */
    public EarlierSending findEarlier(OpenMailboxes mailboxes, MailFolders folders,
                                                   StalwartNewEmail email, String sentId) {
        // The id both requests gave the mail
        String messageId = email.messageId().getFirst();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.EARLIER_FINDING, messageId);
        // It is still in Drafts, or in Sent
        List<String> foldersToLookIn = new ArrayList<>(email.mailboxIds().keySet());
        // One that was sent has moved there
        foldersToLookIn.add(sentId);
        // The mail server finds it by the id it carries
        StalwartRecentEmails recent = stalwartSubmissionClient.findRecentEmails(mailboxes.accessToken(),
                mailboxes.ownAccountId(), foldersToLookIn, messageId);
        // Being there does not mean that it was sent
        EarlierSending earlier = selectSent(mailboxes, folders, recent, messageId, sentId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.EARLIER_FOUND, messageId,
                earlier.sent().isPresent());
        return earlier;
    }

    /**
     * Moves copies of a mail that were not sent to the trash. The user has the text on screen or in the mail that was
     * sent, so they would be in the way. A copy that cannot be moved stays, which harms nobody.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param folders   the folders of the user's own mailbox
     * @param emailIds  the copies, often none
     */
    public void discardUnsent(OpenMailboxes mailboxes, MailFolders folders, List<String> emailIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.COPIES_DISCARDING,
                emailIds.size());
        // Each by itself, so one that is gone does not keep the others
        int discarded = discardEach(mailboxes, folders, emailIds);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.COPIES_DISCARDED, discarded);
    }

    /**
     * Finds the addresses the server turned down, and why. When they cannot be read the mail counts as sent,
     * which it is.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param emailId   the mail
     * @return the addresses with the reasons; almost always none
     */
    public List<StalwartRefusedRecipient> findRefused(OpenMailboxes mailboxes, String emailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REFUSED_FINDING, emailId);
        // What the server says for each recipient
        List<StalwartRefusedRecipient> refused = readRefused(mailboxes, emailId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REFUSED_FOUND, emailId,
                refused.size());
        return refused;
    }

    /**
     * Stops a mail for everybody when some of its addresses were turned down.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param email     the mail
     * @param sent      its sending
     * @param refused   the addresses that were turned down
     * @return whether nobody gets it; false when all do, or when the others get it because it was too late to stop it
     *         or the server refused to
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when nobody knows whether it was stopped
     */
    public boolean stop(OpenMailboxes mailboxes, StalwartNewEmail email, StalwartSentEmail sent,
                        List<StalwartRefusedRecipient> refused) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_STOPPING, sent.emailId(),
                refused.size());
        // Only when somebody would be left out
        boolean isStopped = cancelForAll(mailboxes, email, sent, refused);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_STOPPED, sent.emailId(),
                isStopped);
        return isStopped;
    }

    private EarlierSending selectSent(OpenMailboxes mailboxes, MailFolders folders, StalwartRecentEmails recent,
                                      String messageId, String sentId) {
        Optional<StalwartSentEmail> sent = Optional.empty();
        List<String> unsentCopies = new ArrayList<>();
        boolean isBeingSent = false;
        Instant settledBefore = Instant.now(clock).minus(MailboxConstant.SENDING_SETTLE_PERIOD);
        // Almost always none; a request that was refused halfway can have left a copy beside the mail that was sent
        for (StalwartEmail email : recent.emails()) {
            Optional<StalwartSubmission> submission = stalwartSubmissionClient.findSubmission(
                    mailboxes.accessToken(), mailboxes.ownAccountId(), email.id());
            boolean isInSent = email.mailboxIds().containsKey(sentId);
            // One that is on its way or arrived is the mail the user means
            if (submission.isPresent() && !submission.get().isCanceled()) {
                sent = Optional.of(new StalwartSentEmail(email.id(), submission.get().id(), null));
            } else if (isInSent && submission.isEmpty()) {
                // The server forgets a sending after a while, and what is in Sent by then was sent
                sent = Optional.of(new StalwartSentEmail(email.id(), null, null));
            } else if (isInSent) {
                // It was called back, so nobody got it, and it must not stay in Sent
                mailChangeHelper.discard(mailboxes, new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(),
                        email.id()), folders);
            } else if (submission.isEmpty()) {
                // One in Drafts that was called back is the draft the user goes on with; this one never left
                unsentCopies.add(email.id());
                // The request that wrote it only just now may still be about to send it
                isBeingSent = isBeingSent || (email.receivedAt() != null
                        && email.receivedAt().isAfter(settledBefore));
            }
        }
        // One that was sent answers the question, whatever another request is doing
        mailboxValidator.ensureSettled(sent.isPresent() || !isBeingSent, messageId);
        return new EarlierSending(sent, unsentCopies, recent.state());
    }

    private int discardEach(OpenMailboxes mailboxes, MailFolders folders, List<String> emailIds) {
        int discarded = 0;
        // One at most, unless earlier requests failed in the same way
        for (String emailId : emailIds) {
            try {
                mailChangeHelper.discard(mailboxes, new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(),
                        emailId), folders);
                discarded++;
            } catch (ApplicationException exception) {
                // rule-10-no-op -- reason: what became of the mail matters more to the user than a copy of it.
                loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.COPY_NOT_DISCARDED,
                        emailId, exception.getClass().getSimpleName());
            }
        }
        return discarded;
    }

    private List<StalwartRefusedRecipient> readRefused(OpenMailboxes mailboxes, String emailId) {
        try {
            Optional<StalwartSubmission> submission = stalwartSubmissionClient.findSubmission(mailboxes.accessToken(),
                    mailboxes.ownAccountId(), emailId);
            // The server forgets a sending after a while
            if (submission.isPresent()) {
                return submission.get().refusedRecipients();
            }
            return List.of();
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the mail is on its way; an error here would say that it is not.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNREAD, emailId,
                    exception.getClass().getSimpleName());
            return List.of();
        }
    }

    private boolean cancelForAll(OpenMailboxes mailboxes, StalwartNewEmail email, StalwartSentEmail sent,
                                 List<StalwartRefusedRecipient> refused) {
        // Everybody gets it
        if (refused.isEmpty()) {
            return false;
        }
        // Nobody gets it, so there is nothing left to stop
        if (refused.size() >= email.listRecipients().size()) {
            return true;
        }
        // The server no longer knows the sending, so the others have it
        if (sent.submissionId() == null) {
            return false;
        }
        try {
            // The others are still waiting for it, so it can be stopped for them too
            return stalwartSubmissionClient.cancelSending(mailboxes.accessToken(), mailboxes.ownAccountId(),
                    sent.submissionId());
        } catch (StalwartOutcomeUnknownException exception) {
            // Sent or called back: the user must not be told either
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNCLEAR, exception,
                    email.messageId());
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the others get the mail, and the answer names the addresses that do not.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.CANCEL_FAILED,
                    sent.submissionId(), exception.getClass().getSimpleName());
            return false;
        }
    }
}
