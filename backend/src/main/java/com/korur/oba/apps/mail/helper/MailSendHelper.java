package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSubmission;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Sends a mail once, and to all of its recipients or to none, so the user always knows where they stand.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailSendHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailSendHelper.class);

    // The mails that are being handed over now, by the ids they carry
    private final Set<String> messageIdsInHand = ConcurrentHashMap.newKeySet();

    private final MailChangeHelper mailChangeHelper;
    private final MailTransferLimiter mailTransferLimiter;
    private final MailboxValidator mailboxValidator;
    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final LoggingService loggingService;

    /**
     * Sends a mail, unless an earlier request with the same id did.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param folders   the folders of the user's own mailbox
     * @param email     the mail, with an id of its own
     * @param sender    the address it is from
     * @param sentId    the folder it moves to
     * @return the mail, with the addresses that were left out when it was too late to stop it for the others
     * @throws ValidationException when the server did not take it; no copy of it is left behind
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when nobody knows whether it was sent
     */
    public SentMail send(OpenMailboxes mailboxes, MailFolders folders, StalwartNewEmail email,
                         StalwartIdentity sender, String sentId) {
        mailboxValidator.ensureRecipients(email.to());
        // Of two requests at the same moment neither would find the mail of the other
        ensureOnlyRequest(email.messageId().getFirst());
        StalwartSentEmail sent;
        try {
            // The user tries again when an answer was lost, and the first request may have sent it
            Optional<StalwartSentEmail> earlier = findEarlier(mailboxes, folders, email, sentId);
            if (earlier.isPresent()) {
                sent = earlier.get();
            } else {
                sent = handOver(mailboxes, email, sender, sentId);
            }
        } catch (StalwartOutcomeUnknownException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNCLEAR,
                    email.messageId());
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        } finally {
            messageIdsInHand.remove(email.messageId().getFirst());
        }
        if (sent.refusal() != null) {
            // A mail that was refused must not look like one that was sent
            discardCopy(mailboxes, folders, sent.emailId());
            throw buildRefusal(email, sent);
        }
        List<String> refused = readRefused(mailboxes, sent.emailId());
        if (!refused.isEmpty() && isStopped(mailboxes, email, sent, refused)) {
            discardCopy(mailboxes, folders, sent.emailId());
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.RECIPIENT_REFUSED,
                    refused.size(), sent.emailId());
            throw new ValidationException(ExceptionDomainMailError.VAL_RECIPIENT_REFUSED,
                    Map.of(MailboxConstant.ERROR_RECIPIENTS, refused));
        }
        return new SentMail(sent.emailId(), sent.submissionId(), refused);
    }

    private StalwartSentEmail handOver(OpenMailboxes mailboxes, StalwartNewEmail email, StalwartIdentity sender,
                                       String sentId) {
        try (MailTransferLimiter.Turn turn = mailTransferLimiter.enterMail(mailboxes.ownAccountId(), email)) {
            return stalwartSubmissionClient.sendEmail(mailboxes.accessToken(), mailboxes.ownAccountId(), email, sender,
                    sentId, MailboxConstant.SEND_HOLD_SECONDS);
        }
    }

    private void ensureOnlyRequest(String messageId) {
        if (!messageIdsInHand.add(messageId)) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_IN_HAND, messageId);
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        }
    }

    private Optional<StalwartSentEmail> findEarlier(OpenMailboxes mailboxes, MailFolders folders,
                                                    StalwartNewEmail email, String sentId) {
        List<String> folderIds = new ArrayList<>(email.mailboxIds().keySet());
        folderIds.add(sentId);
        Optional<StalwartEmail> earlier = stalwartSubmissionClient.findRecentEmail(mailboxes.accessToken(),
                mailboxes.ownAccountId(), folderIds, email.messageId().getFirst());
        if (earlier.isEmpty()) {
            return Optional.empty();
        }
        String emailId = earlier.get().id();
        Optional<StalwartSubmission> submission = stalwartSubmissionClient.findSubmission(mailboxes.accessToken(),
                mailboxes.ownAccountId(), emailId);
        if (submission.isPresent() && !submission.get().isCanceled()) {
            return Optional.of(new StalwartSentEmail(emailId, submission.get().id(), null));
        }
        // One in Drafts was undone or never left
        if (!earlier.get().mailboxIds().containsKey(sentId)) {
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

    private ValidationException buildRefusal(StalwartNewEmail email, StalwartSentEmail sent) {
        Matcher outside = MailboxConstant.OUTSIDE_REFUSAL.matcher(sent.refusal());
        if (!outside.find()) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.MAIL_NOT_SENT,
                    sent.emailId());
            return new ValidationException(ExceptionDomainMailError.VAL_MAIL_NOT_SENT);
        }
        // The server names the domain, and the user needs the addresses
        String domain = outside.group(1).toLowerCase(Locale.ROOT);
        List<String> addresses = new ArrayList<>();
        for (StalwartEmailAddress recipient : email.to()) {
            if (recipient.email().toLowerCase(Locale.ROOT).endsWith("@" + domain)) {
                addresses.add(recipient.email());
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.RECIPIENT_OUTSIDE, domain);
        return new ValidationException(ExceptionDomainMailError.VAL_RECIPIENT_OUTSIDE,
                Map.of(MailboxConstant.ERROR_RECIPIENTS, addresses));
    }

    // The server counts a mail as sent when it turned down some of the addresses, and even all of them.
    private List<String> readRefused(OpenMailboxes mailboxes, String emailId) {
        try {
            Optional<StalwartSubmission> submission = stalwartSubmissionClient.findSubmission(mailboxes.accessToken(),
                    mailboxes.ownAccountId(), emailId);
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

    private boolean isStopped(OpenMailboxes mailboxes, StalwartNewEmail email, StalwartSentEmail sent,
                              List<String> refused) {
        if (refused.size() >= email.to().size()) {
            return true;
        }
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

    private void discardCopy(OpenMailboxes mailboxes, MailFolders folders, String emailId) {
        // The user still has the text on screen, and their draft, so this copy would only be in the way
        mailChangeHelper.discard(mailboxes, new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(), emailId),
                folders);
    }
}
