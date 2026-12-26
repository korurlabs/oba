package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailRecipients;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.request.MailboxFileRequest;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.util.MailDirectionUtil;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.apps.mail.util.MailHeaderTextUtil;
import com.korur.oba.apps.mail.util.MailRecipientUtil;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.constant.StalwartMailConstant;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;

/**
 * Puts a mail together from what the user wrote.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailComposeHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailComposeHelper.class);
    // The name a mail gives its text, by which the server finds it in the same request.
    private static final String TEXT_PART = "text";
    private static final String REPLY_PREFIX = "Re: ";

    private final StalwartSubmissionClient stalwartSubmissionClient;
    private final MailboxValidator mailboxValidator;
    private final LoggingService loggingService;

    /**
     * Finds the sender address of a mailbox. The mail server lists only the addresses this user may send from.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mailbox   the mailbox to send from
     * @return the address
     * @throws ValidationException VAL_SENDER_NOT_ALLOWED when the user may not send from it
     */
    public StalwartIdentity findSender(OpenMailboxes mailboxes, MailboxKey mailbox) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDER_FINDING, mailbox);
        // The addresses this user may send from
        List<StalwartIdentity> identities = stalwartSubmissionClient.listIdentities(mailboxes.accessToken(),
                mailboxes.ownAccountId());
        // The one of this mailbox
        StalwartIdentity sender = mailboxValidator.ensureSender(selectIdentity(identities, mailboxes, mailbox),
                mailbox);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDER_FOUND, mailbox);
        return sender;
    }

    /**
     * Finds the sender address of a reply. The user cannot choose it, so it is never one they did not write from: a
     * reply to a mail they sent from info leaves from info, or not at all once they may no longer send from there.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param answered  the mail it answers
     * @param isOwnMail whether the user's side sent that mail
     * @return the address
     * @throws ValidationException VAL_SENDER_NOT_ALLOWED when the user may not send from it, or not any more
     */
    public StalwartIdentity findReplySender(OpenMailboxes mailboxes, FoundMail answered, boolean isOwnMail) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REPLY_SENDER_FINDING, answered);
        // The mailbox the conversation goes on from
        Optional<MailboxKey> sender = MailDirectionUtil.findSender(mailboxes, answered.location().mailbox(), isOwnMail,
                answered.email());
        // One the user has now
        MailboxKey mailbox = mailboxValidator.ensureSenderMailbox(sender, answered);
        // Its address, if the mail server still lets the user send from it
        StalwartIdentity identity = findSender(mailboxes, mailbox);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REPLY_SENDER_FOUND, answered);
        return identity;
    }

    /**
     * Builds a new mail.
     *
     * @param request        what the user wrote
     * @param sendId         the id it can be found by when it is sent again, or null for a draft
     * @param sender         the address it is from
     * @param draftsFolderId the folder it starts in
     * @return the mail
     * @throws ValidationException VAL_RECIPIENTS_TOO_MANY when it is for more people than one mail may go to
     */
    public StalwartNewEmail buildMail(MailboxWriteRequest request, UUID sendId, StalwartIdentity sender,
                                      String draftsFolderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_COMPOSING,
                request.attachments().size());
        // Whom it is for, each address once
        List<StalwartEmailAddress> recipients = selectRecipients(request.to(), List.of());
        // Who else gets it; somebody who is in To already is not named again
        List<StalwartEmailAddress> copyRecipients = selectRecipients(request.cc(), recipients);
        // A draft over the limit could not be sent either
        mailboxValidator.ensureRecipientCount(recipients.size() + copyRecipients.size());
        // What every mail has, and what makes it this one
        StalwartNewEmail mail = start(sender, draftsFolderId, request.text(), request.attachments())
                .messageId(buildMessageId(sendId, sender))
                .to(recipients)
                .cc(copyRecipients)
                .subject(request.subject())
                .build();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_COMPOSED,
                mail.attachments().size(), mail.listRecipients().size());
        return mail;
    }

    /**
     * Finds whom a reply goes to. The client sends no addresses, so a reply reaches only people the mail names.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param answered  the mail it answers
     * @param isOwnMail whether the user's side sent that mail, so the reply goes to its recipients again
     * @param sender    the address it is from
     * @param isToAll   whether everybody the mail was for gets it
     * @return the people; nobody when the mail names none to answer
     * @throws ValidationException VAL_RECIPIENTS_TOO_MANY when they are more than one mail may go to
     */
    public MailRecipients findReplyRecipients(OpenMailboxes mailboxes, StalwartEmail answered, boolean isOwnMail,
                                              StalwartIdentity sender, boolean isToAll) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REPLY_RECIPIENTS_FINDING,
                isToAll);
        // The same people the user was shown
        MailRecipients recipients = selectAnswered(mailboxes, answered, isOwnMail, sender, isToAll);
        // The mail may have come from a system that writes to more
        mailboxValidator.ensureRecipientCount(recipients.to().size() + recipients.cc().size());
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.REPLY_RECIPIENTS_FOUND, isToAll,
                recipients.to().size(), recipients.cc().size());
        return recipients;
    }

    /**
     * Builds the reply to a mail, in the same conversation.
     *
     * @param request        what the user wrote
     * @param answered       the mail it answers
     * @param recipients     whom it goes to
     * @param sender         the address it is from
     * @param draftsFolderId the folder it starts in
     * @return the reply
     */
    public StalwartNewEmail buildReply(MailboxReplyRequest request, StalwartEmail answered,
                                       MailRecipients recipients, StalwartIdentity sender, String draftsFolderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_COMPOSING,
                request.attachments().size());
        // Other mail programs find the conversation by the ids of the mails before it
        List<String> references = new ArrayList<>(answered.references());
        // The answered mail comes last, after the ones before it
        references.addAll(answered.messageId());
        // What every mail has, and what makes it a reply
        StalwartNewEmail reply = start(sender, draftsFolderId, request.text(), request.attachments())
                .messageId(buildMessageId(request.sendId(), sender))
                .to(recipients.to())
                .cc(recipients.cc())
                .subject(buildReplySubject(answered.subject()))
                .inReplyTo(answered.messageId())
                .references(references)
                .build();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_COMPOSED,
                reply.attachments().size(), reply.listRecipients().size());
        return reply;
    }

    private Optional<StalwartIdentity> selectIdentity(List<StalwartIdentity> identities, OpenMailboxes mailboxes,
                                                      MailboxKey mailbox) {
        StalwartAccount account = mailboxes.accounts().get(mailbox);
        // Nobody writes from a mailbox they are not in
        if (account == null) {
            return Optional.empty();
        }
        // The server's entry for the address of that mailbox
        for (StalwartIdentity identity : identities) {
            // Capitals make no difference in an address
            if (account.name().equalsIgnoreCase(identity.email())) {
                return Optional.of(identity);
            }
        }
        return Optional.empty();
    }

    private List<StalwartEmailAddress> selectRecipients(List<String> addresses, List<StalwartEmailAddress> named) {
        Set<String> known = new HashSet<>();
        // Capitals make no difference in an address
        for (StalwartEmailAddress recipient : named) {
            known.add(recipient.email().toLowerCase(Locale.ROOT));
        }
        List<StalwartEmailAddress> recipients = new ArrayList<>();
        // In the order the user wrote them
        for (String written : addresses) {
            String address = written.trim();
            // A draft may have an empty line, and nobody gets a mail twice
            if (!address.isEmpty() && known.add(address.toLowerCase(Locale.ROOT))) {
                recipients.add(new StalwartEmailAddress(null, address));
            }
        }
        return recipients;
    }

    private List<String> buildMessageId(UUID sendId, StalwartIdentity sender) {
        // A draft is never sent as it is, so the mail server may number it
        if (sendId == null) {
            return null;
        }
        return List.of(sendId + sender.email().substring(sender.email().lastIndexOf('@')));
    }

    private StalwartNewEmail.StalwartNewEmailBuilder start(StalwartIdentity sender, String draftsFolderId, String text,
                                                           List<MailboxFileRequest> files) {
        List<Map<String, String>> attachments = new ArrayList<>();
        // The mail server has the files already, so the mail only names them
        for (MailboxFileRequest file : files) {
            attachments.add(Map.of(FIELD_BLOB_ID, file.id(), FIELD_TYPE, file.contentType(),
                    FIELD_NAME, MailFileNameUtil.clean(file.name()), FIELD_DISPOSITION, VALUE_ATTACHMENT));
        }
        return StalwartNewEmail.builder()
                .mailboxIds(Map.of(draftsFolderId, true))
                .keywords(Map.of(StalwartMailConstant.KEYWORD_DRAFT, true, StalwartMailConstant.KEYWORD_SEEN, true))
                .from(List.of(new StalwartEmailAddress(sender.name(), sender.email())))
                .textBody(List.of(Map.of(FIELD_PART_ID, TEXT_PART, FIELD_TYPE, MailboxConstant.TYPE_TEXT)))
                .bodyValues(Map.of(TEXT_PART, Map.of(FIELD_VALUE, text)))
                .attachments(attachments);
    }

    private MailRecipients selectAnswered(OpenMailboxes mailboxes, StalwartEmail answered, boolean isOwnMail,
                                          StalwartIdentity sender, boolean isToAll) {
        // The user chose to answer everybody
        if (isToAll) {
            return MailRecipientUtil.findForReplyAll(mailboxes, answered, isOwnMail, sender.email());
        }
        return MailRecipientUtil.findForReply(answered, isOwnMail);
    }

    private String buildReplySubject(String subject) {
        // A mail needs no subject
        if (subject == null) {
            return REPLY_PREFIX.trim();
        }
        String reply = REPLY_PREFIX + subject;
        // One mark is enough, however often a mail went to and fro
        if (subject.toLowerCase(Locale.ROOT).startsWith(REPLY_PREFIX.trim().toLowerCase(Locale.ROOT))) {
            reply = subject;
        }
        // Somebody else wrote it, so it is held to what a typed subject is
        return MailHeaderTextUtil.clean(reply, MailboxConstant.SUBJECT_MAX_LENGTH);
    }
}
