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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.request.MailboxFileRequest;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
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
    private static final String TEXT_PART = "text";
    private static final String REPLY_PREFIX = "Re: ";

    private final StalwartSubmissionClient stalwartSubmissionClient;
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
        // The mailbox's own address, if the user is in it
        String address = "";
        if (mailboxes.accounts().containsKey(mailbox)) {
            address = mailboxes.accounts().get(mailbox).name();
        }
        // The server's entry for that address
        for (StalwartIdentity identity : stalwartSubmissionClient.listIdentities(mailboxes.accessToken(),
                mailboxes.ownAccountId())) {
            if (address.equalsIgnoreCase(identity.email())) {
                return identity;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.SENDER_NOT_ALLOWED, mailbox);
        throw new ValidationException(ExceptionDomainMailError.VAL_SENDER_NOT_ALLOWED);
    }

    /**
     * Builds a new mail.
     *
     * @param request        what the user wrote
     * @param sendId         the id it can be found by when it is sent again, or null for a draft
     * @param sender         the address it is from
     * @param draftsFolderId the folder it starts in
     * @return the mail
     */
    public StalwartNewEmail buildMail(MailboxWriteRequest request, UUID sendId, StalwartIdentity sender,
                                      String draftsFolderId) {
        // A draft may have no recipient yet
        List<StalwartEmailAddress> recipients = new ArrayList<>();
        if (!request.to().isBlank()) {
            // The mail server takes an address with a capital letter for another one
            recipients.add(new StalwartEmailAddress(null, request.to().trim().toLowerCase(Locale.ROOT)));
        }
        return start(sender, draftsFolderId, request.text(), request.attachments())
                .messageId(buildMessageId(sendId, sender))
                .to(recipients)
                .subject(request.subject())
                .build();
    }

    /**
     * Builds the reply to a mail, in the same conversation.
     *
     * @param request        what the user wrote
     * @param answered       the mail it answers
     * @param isOwnMail      whether the user's side sent that mail, so the reply goes to its recipient again
     * @param sender         the address it is from
     * @param draftsFolderId the folder it starts in
     * @return the reply; without a recipient when the mail names nobody to answer
     */
    public StalwartNewEmail buildReply(MailboxReplyRequest request, StalwartEmail answered, boolean isOwnMail,
                                       StalwartIdentity sender, String draftsFolderId) {
        // Who the answer goes to
        List<StalwartEmailAddress> recipients = selectReplyRecipients(answered, isOwnMail);
        // Other mail programs find the conversation by these ids
        List<String> references = new ArrayList<>(answered.references());
        // The answered mail comes last, after the ones before it
        references.addAll(answered.messageId());
        return start(sender, draftsFolderId, request.text(), request.attachments())
                .messageId(buildMessageId(request.sendId(), sender))
                .to(recipients)
                .subject(buildReplySubject(answered.subject()))
                .inReplyTo(answered.messageId())
                .references(references)
                .build();
    }

    private List<String> buildMessageId(UUID sendId, StalwartIdentity sender) {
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
                .keywords(Map.of(MailboxConstant.KEYWORD_DRAFT, true, MailboxConstant.KEYWORD_SEEN, true))
                .from(List.of(new StalwartEmailAddress(sender.name(), sender.email())))
                .textBody(List.of(Map.of(FIELD_PART_ID, TEXT_PART, FIELD_TYPE, MailboxConstant.TYPE_TEXT)))
                .bodyValues(Map.of(TEXT_PART, Map.of(FIELD_VALUE, text)))
                .attachments(attachments);
    }

    private List<StalwartEmailAddress> selectReplyRecipients(StalwartEmail answered, boolean isOwnMail) {
        if (isOwnMail) {
            return answered.to();
        }
        if (!answered.replyTo().isEmpty()) {
            return answered.replyTo();
        }
        return answered.from();
    }

    private String buildReplySubject(String subject) {
        if (subject == null) {
            return REPLY_PREFIX.trim();
        }
        if (subject.toLowerCase(Locale.ROOT).startsWith(REPLY_PREFIX.trim().toLowerCase(Locale.ROOT))) {
            return subject;
        }
        return REPLY_PREFIX + subject;
    }
}
