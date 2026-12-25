package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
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
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailSendHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailSendHelper.class);

    // The mails that are being handed over now, by the ids they carry
    private final Set<String> messageIdsInHand = ConcurrentHashMap.newKeySet();

    private final MailSentHelper mailSentHelper;
    private final MailChangeHelper mailChangeHelper;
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
        // The id that tells a repeated request from a new mail
        String messageId = email.messageId().getFirst();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_SENDING, messageId);
        // A mail goes to real addresses only
        mailboxValidator.ensureRecipients(email.to());
        // Of two requests at the same moment neither would find the mail of the other
        mailboxValidator.ensureOnlyRequest(messageIdsInHand.add(messageId), messageId);
        // Hand it over, or find what an earlier request handed over
        StalwartSentEmail sent = handOver(mailboxes, folders, email, sender, sentId);
        // A mail that was refused must not look like one that was sent
        discardCopy(sent.refusal() != null, mailboxes, folders, sent.emailId());
        // The user learns which address or that it was not sent
        mailboxValidator.ensureTaken(sent, email.to());
        // The server counts a mail as sent when it turned down some of the addresses, and even all of them
        List<String> refused = mailSentHelper.findRefused(mailboxes, sent.emailId());
        // It goes to all or to none, as long as it can still be stopped
        boolean isStopped = mailSentHelper.stop(mailboxes, email, sent, refused);
        // Nobody got it, so it does not stay in Sent
        discardCopy(isStopped, mailboxes, folders, sent.emailId());
        // The user learns which addresses cannot receive mail
        mailboxValidator.ensureReceived(isStopped, refused, sent.emailId());
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_SENT, messageId,
                sent.emailId());
        return new SentMail(sent.emailId(), sent.submissionId(), refused);
    }

    private StalwartSentEmail handOver(OpenMailboxes mailboxes, MailFolders folders, StalwartNewEmail email,
                                       StalwartIdentity sender, String sentId) {
        try {
            // The user tries again when an answer was lost, and the first request may have sent it
            Optional<StalwartSentEmail> earlier = mailSentHelper.findEarlier(mailboxes, folders, email, sentId);
            // A mail is sent once, however often the request arrives
            if (earlier.isPresent()) {
                return earlier.get();
            }
            return stalwartSubmissionClient.sendEmail(mailboxes.accessToken(), mailboxes.ownAccountId(), email, sender,
                    sentId, MailboxConstant.SEND_HOLD_SECONDS);
        } catch (StalwartOutcomeUnknownException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDING_UNCLEAR,
                    email.messageId());
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        } finally {
            messageIdsInHand.remove(email.messageId().getFirst());
        }
    }

    private void discardCopy(boolean isUnsent, OpenMailboxes mailboxes, MailFolders folders, String emailId) {
        // The user still has the text on screen, and their draft, so a copy that was not sent would be in the way
        if (isUnsent) {
            mailChangeHelper.discard(mailboxes, new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(), emailId),
                    folders);
        }
    }
}
