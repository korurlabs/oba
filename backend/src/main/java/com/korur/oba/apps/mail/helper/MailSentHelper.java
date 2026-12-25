package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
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
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class MailSentHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailSentHelper.class);

    private final MailChangeHelper mailChangeHelper;
    private final MailboxValidator mailboxValidator;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final LoggingService loggingService;

    /**
     * Finds the mail an earlier request with the same id sent. A copy in Sent that was called back leaves it.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param folders   the folders of the user's own mailbox
     * @param email     the mail that is to be sent now
     * @param sentId    the folder sent mail is in
     * @return the mail that was sent, or empty when none was
     * @throws StalwartOutcomeUnknownException when the server fails, so nobody knows
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when an earlier request may still be sending it
     */
    public Optional<StalwartSentEmail> findEarlier(OpenMailboxes mailboxes, MailFolders folders,
                                                   StalwartNewEmail email, String sentId) {
        // The id both requests gave the mail
        String messageId = email.messageId().getFirst();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.EARLIER_FINDING, messageId);
        // It is still in Drafts, or in Sent
        List<String> folderIds = new ArrayList<>(email.mailboxIds().keySet());
        // One that was sent has moved there
        folderIds.add(sentId);
        // The mail server finds it by the id it carries
        Optional<StalwartEmail> earlier = stalwartSubmissionClient.findRecentEmail(mailboxes.accessToken(),
                mailboxes.ownAccountId(), folderIds, messageId);
        // Being there does not mean that it was sent
        Optional<StalwartSentEmail> sent = selectSent(mailboxes, folders, earlier, sentId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.EARLIER_FOUND, messageId,
                sent.isPresent());
        return sent;
    }

    /**
     * Finds the addresses the server turned down. When they cannot be read the mail counts as sent, which it is.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param emailId   the mail
     * @return the addresses; almost always none
     */
    public List<String> findRefused(OpenMailboxes mailboxes, String emailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REFUSED_FINDING, emailId);
        // What the server says for each recipient
        List<String> refused = readRefused(mailboxes, emailId);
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
     * @return whether nobody gets it; false when all do, or when it was too late to stop it
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when nobody knows whether it was stopped
     */
    public boolean stop(OpenMailboxes mailboxes, StalwartNewEmail email, StalwartSentEmail sent,
                        List<String> refused) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_STOPPING, sent.emailId(),
                refused.size());
        // Only when somebody would be left out
        boolean isStopped = cancelForAll(mailboxes, email, sent, refused);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_STOPPED, sent.emailId(),
                isStopped);
        return isStopped;
    }

    private Optional<StalwartSentEmail> selectSent(OpenMailboxes mailboxes, MailFolders folders,
                                                   Optional<StalwartEmail> earlier, String sentId) {
        // The first request, or one whose mail never arrived
        if (earlier.isEmpty()) {
            return Optional.empty();
        }
        String emailId = earlier.get().id();
        Optional<StalwartSubmission> submission = stalwartSubmissionClient.findSubmission(mailboxes.accessToken(),
                mailboxes.ownAccountId(), emailId);
        // One that is on its way or arrived is the mail the user means
        if (submission.isPresent() && !submission.get().isCanceled()) {
            return Optional.of(new StalwartSentEmail(emailId, submission.get().id(), null));
        }
        // One in Drafts was undone or never left
        if (!earlier.get().mailboxIds().containsKey(sentId)) {
            Instant receivedAt = earlier.get().receivedAt();
            // The request that wrote it only just now may still be about to send it
            boolean isBeingSent = submission.isEmpty() && receivedAt != null
                    && receivedAt.isAfter(Instant.now().minus(MailboxConstant.SENDING_SETTLE_PERIOD));
            mailboxValidator.ensureSettled(!isBeingSent, emailId);
            return Optional.empty();
        }
        // The server forgets a sending after a while, and what is in Sent by then was sent
        if (submission.isEmpty()) {
            return Optional.of(new StalwartSentEmail(emailId, null, null));
        }
        // It was called back, so nobody got it, and it must not stay in Sent beside the one that is sent now
        mailChangeHelper.discard(mailboxes, new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(), emailId),
                folders);
        return Optional.empty();
    }

    private List<String> readRefused(OpenMailboxes mailboxes, String emailId) {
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
                                 List<String> refused) {
        // Everybody gets it
        if (refused.isEmpty()) {
            return false;
        }
        // Nobody gets it, so there is nothing left to stop
        if (refused.size() >= email.to().size()) {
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
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNCLEAR,
                    email.messageId());
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the answer names the addresses that did not get it.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_NOT_CANCELED,
                    sent.submissionId());
            return false;
        }
    }
}
