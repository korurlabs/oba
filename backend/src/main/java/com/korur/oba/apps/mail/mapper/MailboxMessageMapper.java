package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.helper.MailBlockHelper;
import com.korur.oba.apps.mail.helper.MailFileListHelper;
import com.korur.oba.apps.mail.helper.MailFileNameHelper;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;

/**
 * Maps a mail of the mail server to the responses of the Mail app.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
public class MailboxMessageMapper {

    /**
     * Maps a mail to a row of a list.
     *
     * @param key     the mailbox it is in
     * @param account the mail server's account of that mailbox
     * @param folder  the folder it is in
     * @param email   the mail
     * @return the row
     */
    public MailboxMessageSummaryResponse toSummaryResponse(MailboxKey key, StalwartAccount account,
                                                           MailboxFolder folder, StalwartEmail email) {
        boolean isOutgoing = isOutgoing(account, folder, email);
        return MailboxMessageSummaryResponse.builder()
                .id(new MailLocation(key, account.id(), email.id()).toMailId())
                .folder(folder)
                .mailbox(selectSharedMailbox(key))
                .contact(selectContact(email, isOutgoing))
                .isOutgoing(isOutgoing)
                .date(email.receivedAt())
                .subject(Objects.requireNonNullElse(email.subject(), ""))
                .preview(Objects.requireNonNullElse(email.preview(), ""))
                .isUnread(!isOutgoing && !email.hasKeyword(MailboxConstant.KEYWORD_SEEN))
                .blocked(MailBlockHelper.isBlocked(folder, email))
                .answer(selectAnswer(email))
                .build();
    }

    /**
     * Maps a mail with what is inside it.
     *
     * @param mail       the mail and where it is
     * @param mailboxes  the mailboxes the user's sign-in opened
     * @param content    its text and HTML, already safe to show
     * @param invitation the invitation in it, or null
     * @return the whole mail
     */
    public MailboxMessageResponse toMessageResponse(FoundMail mail, OpenMailboxes mailboxes, MailContent content,
                                                    MailboxInvitationResponse invitation) {
        StalwartAccount account = mailboxes.accounts().get(mail.location().mailbox());
        return MailboxMessageResponse.builder()
                .row(toSummaryResponse(mail.location().mailbox(), account, mail.folder(), mail.email()))
                .from(findSender(mail.email(), mailboxes))
                .text(content.text())
                .html(content.html())
                .hasBlockedImages(content.hasBlockedImages())
                .isCut(content.isCut())
                .isAutomatic(isAutomatic(mail.email()))
                .attachments(toAttachmentResponses(mail))
                .invitation(invitation)
                .build();
    }

    /**
     * Maps the event of an invitation. One of whole days has dates, which are the same in every time zone.
     *
     * @param event  the event
     * @param isFree whether the user has nothing else then
     * @return the invitation
     */
    public MailboxInvitationResponse toInvitationResponse(StalwartCalendarEvent event, boolean isFree) {
        MailboxInvitationResponse.MailboxInvitationResponseBuilder invitation = MailboxInvitationResponse.builder()
                .isAllDay(event.isAllDay())
                .isFree(isFree);
        if (event.isAllDay()) {
            return invitation.startDate(event.start().toLocalDate()).endDate(event.lastDay()).build();
        }
        return invitation.startsAt(event.utcStart()).endsAt(event.utcEnd()).build();
    }

    private boolean isAutomatic(StalwartEmail email) {
        boolean isSubmittedBySystem = email.autoSubmitted() != null
                && !MailboxConstant.WRITTEN_BY_A_PERSON.equalsIgnoreCase(email.autoSubmitted().trim());
        if (isSubmittedBySystem || email.listId() != null) {
            return true;
        }
        for (StalwartEmailAddress sender : email.from()) {
            for (String automaticSender : MailboxConstant.AUTOMATIC_SENDERS) {
                if (sender.email() != null && sender.email().toLowerCase(Locale.ROOT).startsWith(automaticSender)) {
                    return true;
                }
            }
        }
        return false;
    }

    private List<MailboxAttachmentResponse> toAttachmentResponses(FoundMail mail) {
        List<MailboxAttachmentResponse> attachments = new ArrayList<>();
        if (mail.isBlocked()) {
            return attachments;
        }
        for (StalwartEmailPart file : MailFileListHelper.list(mail.email())) {
            String contentType = MailboxConstant.TYPE_UNKNOWN;
            if (file.type() != null && MailboxConstant.CONTENT_TYPE.matcher(file.type()).matches()) {
                contentType = file.type();
            }
            attachments.add(new MailboxAttachmentResponse(file.blobId(), MailFileNameHelper.clean(file.name()),
                    contentType, file.size()));
        }
        return attachments;
    }

    private MailboxKey findSender(StalwartEmail email, OpenMailboxes mailboxes) {
        for (StalwartEmailAddress sender : email.from()) {
            for (Map.Entry<MailboxKey, StalwartAccount> mailbox : mailboxes.accounts().entrySet()) {
                if (mailbox.getValue().name().equalsIgnoreCase(sender.email())) {
                    return mailbox.getKey();
                }
            }
        }
        return MailboxKey.OWN;
    }

    private boolean isOutgoing(StalwartAccount account, MailboxFolder folder, StalwartEmail email) {
        if (folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT) {
            return true;
        }
        // A sent mail that was archived is still the user's own
        return !email.from().isEmpty() && account.name().equalsIgnoreCase(email.from().getFirst().email());
    }

    private MailboxKey selectSharedMailbox(MailboxKey key) {
        if (key == MailboxKey.OWN) {
            return null;
        }
        return key;
    }

    private MailboxContactResponse selectContact(StalwartEmail email, boolean isOutgoing) {
        List<StalwartEmailAddress> otherSide = email.from();
        if (isOutgoing) {
            otherSide = email.to();
        }
        if (otherSide.isEmpty()) {
            return new MailboxContactResponse("", "");
        }
        StalwartEmailAddress contact = otherSide.getFirst();
        String address = Objects.requireNonNullElse(contact.email(), "");
        if (contact.name() == null || contact.name().isBlank()) {
            return new MailboxContactResponse(address, address);
        }
        return new MailboxContactResponse(contact.name(), address);
    }

    private MailboxAnswer selectAnswer(StalwartEmail email) {
        if (email.hasKeyword(MailboxConstant.KEYWORD_ACCEPTED)) {
            return MailboxAnswer.ACCEPTED;
        }
        if (email.hasKeyword(MailboxConstant.KEYWORD_DECLINED)) {
            return MailboxAnswer.DECLINED;
        }
        if (email.hasKeyword(MailboxConstant.KEYWORD_ANSWERED)) {
            return MailboxAnswer.REPLIED;
        }
        return null;
    }
}
