package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.EarlierSending;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailHandOver;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartRefusedRecipient;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.exception.StalwartStateChangedException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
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
 * @updated 2026-12-26
 */
@Component
@RequiredArgsConstructor
public class MailSendHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailSendHelper.class);

    private final MailSendRegister mailSendRegister;
    private final MailSentHelper mailSentHelper;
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
     * @return what became of it, with the addresses that did not get it. When nobody got it no copy is left behind
     * @throws ValidationException when the server did not take it for another reason than an address or the limit
     * @throws TooManyRequestsException API_TRANSFERS_BUSY when it has files and got no turn; nothing was sent
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when nobody knows whether it was sent
     */
    public SentMail send(OpenMailboxes mailboxes, MailFolders folders, StalwartNewEmail email,
                         StalwartIdentity sender, String sentId) {
        // The id that tells a repeated request from a new mail
        String messageId = email.messageId().getFirst();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_SENDING, messageId);
        // A mail goes to real addresses only
        mailboxValidator.ensureRecipients(email);
        // Of two requests at the same moment neither would find the mail of the other
        boolean isOnly = mailSendRegister.take(messageId);
        // The second one is told to ask again
        mailboxValidator.ensureOnlyRequest(isOnly, messageId);
        // Hand it over, or find what an earlier request handed over
        MailHandOver handOver = handOver(mailboxes, folders, email, sender, sentId);
        StalwartSentEmail sent = handOver.sent();
        // A mail that was refused must not look like one that was sent
        discardCopy(sent.isRefused(), mailboxes, folders, sent.emailId());
        // The server sends nothing outside the organization
        List<String> outside = selectOutside(sent, email.listRecipients());
        // For any other reason the user learns only that it was not sent
        mailboxValidator.ensureTaken(sent, outside);
        // The server counts a mail as sent when it turned down some of the addresses, and even all of them
        List<StalwartRefusedRecipient> refused = mailSentHelper.findRefused(mailboxes, sent.emailId());
        // It goes to all or to none, as long as it can still be stopped
        boolean isStopped = mailSentHelper.stop(mailboxes, email, sent, refused);
        // Nobody got it, so it does not stay in Sent
        discardCopy(isStopped, mailboxes, folders, sent.emailId());
        // A copy from a try that failed would look like a mail that still has to be sent
        mailSentHelper.discardUnsent(mailboxes, folders, handOver.unsentCopies());
        // A good address must not be named as one to correct
        List<String> named = selectNamed(refused, isStopped);
        // For a reason that is neither an address nor the limit the user learns only that it was not sent
        mailboxValidator.ensureExplained(isExplained(refused, named, isStopped), sent.emailId());
        // The user learns whether it went out and what to do otherwise
        SentMail whatBecameOfTheMail = buildOutcome(handOver, outside, named, isStopped);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_SENT, messageId,
                sent.emailId(), whatBecameOfTheMail.outcome(), handOver.isByEarlierRequest());
        return whatBecameOfTheMail;
    }

    private MailHandOver handOver(OpenMailboxes mailboxes, MailFolders folders, StalwartNewEmail email,
                                  StalwartIdentity sender, String sentId) {
        String messageId = email.messageId().getFirst();
        boolean isHandedOver = false;
        // A mail with files waits for its turn before the look, so that what was found is still true when it goes
        try (MailTransferLimiter.Turn turn = mailTransferLimiter.enterMail(mailboxes.ownAccountId(), email)) {
            // Mail that arrives changes the mailbox too, so a refusal alone does not mean that it was sent
            for (int attempt = 1; attempt <= MailboxConstant.SEND_TRIES_MAX; attempt++) {
                // The user tries again when an answer was lost, and the first request may have sent it
                EarlierSending earlier = mailSentHelper.findEarlier(mailboxes, folders, email, sentId);
                // A mail is sent once, however often the request arrives
                if (earlier.sent().isPresent()) {
                    mailSendRegister.settle(messageId);
                    return new MailHandOver(earlier.sent().get(), true, earlier.unsentCopies());
                }
                // Finding nothing yet does not mean that the server will not send it
                mailboxValidator.ensureSettled(mailSendRegister.isSettled(messageId), messageId);
                try {
                    isHandedOver = true;
                    // The server refuses it when another request got there since the look
                    StalwartSentEmail sent = stalwartSubmissionClient.sendEmail(mailboxes.accessToken(),
                            mailboxes.ownAccountId(), email, sender, earlier.state(), sentId,
                            MailboxConstant.SEND_HOLD_SECONDS);
                    return new MailHandOver(sent, false, earlier.unsentCopies());
                } catch (StalwartStateChangedException exception) {
                    // Nothing was sent, so the next look decides
                    isHandedOver = false;
                    loggingService.warn(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDING_REPEATED,
                            messageId, attempt);
                    mailSentHelper.discardUnsent(mailboxes, folders, exception.getUnsentEmailIds());
                }
            }
        } catch (StalwartOutcomeUnknownException exception) {
            // The next request must not send it while the server may still do so
            if (isHandedOver) {
                mailSendRegister.markUnsettled(messageId);
            }
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNCLEAR, exception,
                    messageId);
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        } finally {
            mailSendRegister.release(messageId);
        }
        // In a mailbox that never stood still the user has to look
        loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNCLEAR, messageId);
        throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
    }

    private List<String> selectOutside(StalwartSentEmail sent, List<StalwartEmailAddress> recipients) {
        List<String> outside = new ArrayList<>();
        // Almost always the server took it
        if (!sent.isRefused()) {
            return outside;
        }
        Matcher refusal = MailboxConstant.OUTSIDE_REFUSAL.matcher(sent.refusal());
        // It refused the mail for something else
        if (!refusal.find()) {
            return outside;
        }
        String domain = "@" + refusal.group(1).toLowerCase(Locale.ROOT);
        // The server names the domain, and the user needs the addresses: there can be more than one
        for (StalwartEmailAddress recipient : recipients) {
            // Capitals make no difference in a domain
            if (recipient.email().toLowerCase(Locale.ROOT).endsWith(domain)) {
                outside.add(recipient.email());
            }
        }
        return outside;
    }

    private List<String> selectNamed(List<StalwartRefusedRecipient> refused, boolean isStopped) {
        List<String> named = new ArrayList<>();
        // A mail that went out names everybody who did not get it; one that did not names only the wrong addresses
        for (StalwartRefusedRecipient recipient : refused) {
            if (!isStopped || recipient.isWrongAddress()) {
                named.add(recipient.address());
            }
        }
        return named;
    }

    private boolean isExplained(List<StalwartRefusedRecipient> refused, List<String> named, boolean isStopped) {
        // It went out, or an address is to be corrected
        if (!isStopped || !named.isEmpty()) {
            return true;
        }
        // Only time helps
        for (StalwartRefusedRecipient recipient : refused) {
            if (recipient.isOverLimit()) {
                return true;
            }
        }
        return false;
    }

    private SentMail buildOutcome(MailHandOver handOver, List<String> outside, List<String> named,
                                  boolean isStopped) {
        StalwartSentEmail sent = handOver.sent();
        // Without a sending there is nothing to call back
        if (!outside.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.RECIPIENT_OUTSIDE,
                    outside.size(), sent.emailId());
            return new SentMail(sent.emailId(), null, handOver.isByEarlierRequest(),
                    MailSendOutcome.RECIPIENT_OUTSIDE, outside);
        }
        // Its sending is canceled, or reached nobody, and no address is to blame
        if (isStopped && named.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SEND_LIMIT_REACHED,
                    sent.emailId());
            return new SentMail(sent.emailId(), null, handOver.isByEarlierRequest(),
                    MailSendOutcome.LIMIT_REACHED, named);
        }
        // Not sent to anybody, because of these
        if (isStopped) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.RECIPIENT_REFUSED,
                    named.size(), sent.emailId());
            return new SentMail(sent.emailId(), null, handOver.isByEarlierRequest(),
                    MailSendOutcome.RECIPIENT_REFUSED, named);
        }
        return new SentMail(sent.emailId(), sent.submissionId(), handOver.isByEarlierRequest(), MailSendOutcome.SENT,
                named);
    }

    private void discardCopy(boolean isUnsent, OpenMailboxes mailboxes, MailFolders folders, String emailId) {
        // The user still has the text on screen, and their draft, so a copy that was not sent would be in the way
        if (isUnsent) {
            mailSentHelper.discardUnsent(mailboxes, folders, List.of(emailId));
        }
    }
}
