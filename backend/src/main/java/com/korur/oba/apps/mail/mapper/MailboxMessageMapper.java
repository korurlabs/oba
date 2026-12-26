package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRecipients;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.dto.response.MailboxReplyAllResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.util.MailBlockUtil;
import com.korur.oba.apps.mail.util.MailDirectionUtil;
import com.korur.oba.apps.mail.util.MailFileListUtil;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.apps.mail.util.MailRecipientUtil;
import com.korur.oba.connect.stalwart.constant.StalwartMailConstant;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;

/**
 * Maps a mail of the mail server to the responses of the Mail app.
 *
 * A missing subject, preview, name or address is answered as an empty text and not as null: the web app shows each of
 * them as it is, and its schema refuses the whole list for one null.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
public class MailboxMessageMapper {

    /**
     * Maps the mails of a view to a page of its list.
     *
     * @param view      what is shown
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param emails    the mails, newest first, with one more than the page holds when there are older ones
     * @param limit     the most mails of the page
     * @return the page
     */
    public MailboxMessagePageResponse toPageResponse(MailboxView view, OpenMailboxes mailboxes,
                                                     List<StalwartEmail> emails, int limit) {
        // The rows, without the mail that only shows that there are older ones
        List<StalwartEmail> shown = emails.subList(0, Math.min(limit, emails.size()));
        return new MailboxMessagePageResponse(toSummaryResponses(view, mailboxes, shown), emails.size() > limit);
    }

    /**
     * Maps a mail to a row of a list.
     *
     * @param key       the mailbox it is in
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param folder    the folder it is in
     * @param email     the mail
     * @return the row
     */
    public MailboxMessageSummaryResponse toSummaryResponse(MailboxKey key, OpenMailboxes mailboxes,
                                                           MailboxFolder folder, StalwartEmail email) {
        // Whose mail it is decides who is shown beside it
        boolean isOutgoing = MailDirectionUtil.isOutgoing(mailboxes, key, folder, email);
        return MailboxMessageSummaryResponse.builder()
                .id(new MailLocation(key, mailboxes.accounts().get(key).id(), email.id()).toMailId())
                .folder(folder)
                .mailbox(selectSharedMailbox(key))
                .contact(selectContact(email, isOutgoing))
                .isOutgoing(isOutgoing)
                .date(email.receivedAt())
                .subject(Objects.requireNonNullElse(email.subject(), ""))
                .preview(Objects.requireNonNullElse(email.preview(), ""))
                .isUnread(isUnread(email, isOutgoing))
                .isBlocked(MailBlockUtil.isBlocked(folder, email))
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
        MailboxKey key = mail.location().mailbox();
        // Its row in a list
        MailboxMessageSummaryResponse row = toSummaryResponse(key, mailboxes, mail.folder(), mail.email());
        // The address a mail written from it starts with, by the same rule as a reply
        Optional<MailboxKey> sender = MailDirectionUtil.findSender(mailboxes, key, row.isOutgoing(), mail.email());
        MailboxKey from = selectOfferedSender(sender);
        // What is inside it
        return MailboxMessageResponse.builder()
                .row(row)
                .from(from)
                .to(toContactResponses(mail.email().to()))
                .cc(toContactResponses(mail.email().cc()))
                .replyTo(toReplyResponse(mail, row.isOutgoing()))
                .replyAll(toReplyAllResponse(mail, mailboxes, row.isOutgoing(), from))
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
     * Maps somebody a mail names.
     *
     * @param person the name and address, as the mail has them
     * @return the contact, with the address for a name when there is none
     */
    public MailboxContactResponse toContactResponse(StalwartEmailAddress person) {
        String address = Objects.requireNonNullElse(person.email(), "");
        // Without a name the address is all there is to show
        if (person.name() == null || person.name().isBlank()) {
            return new MailboxContactResponse(address, address);
        }
        return new MailboxContactResponse(person.name(), address);
    }

    /**
     * Maps the people a mail names, in its order.
     *
     * @param people the names and addresses
     * @return the contacts
     */
    public List<MailboxContactResponse> toContactResponses(List<StalwartEmailAddress> people) {
        List<MailboxContactResponse> contacts = new ArrayList<>();
        // Also somebody twice, because this is what the mail says
        for (StalwartEmailAddress person : people) {
            contacts.add(toContactResponse(person));
        }
        return contacts;
    }

    /**
     * Maps the event of an invitation. One of whole days has dates, which are the same in every time zone.
     *
     * @param event  the event
     * @param isFree whether the user has nothing else then
     * @return the invitation
     */
    public MailboxInvitationResponse toInvitationResponse(StalwartCalendarEvent event, Boolean isFree) {
        // Dates or instants, never both
        return buildInvitation(event, isFree);
    }

    private MailboxInvitationResponse buildInvitation(StalwartCalendarEvent event, Boolean isFree) {
        // Whole days have no time to show
        if (event.isAllDay()) {
            return MailboxInvitationResponse.builder()
                    .isAllDay(true)
                    .startDate(event.start().toLocalDate())
                    .endDate(event.lastDay())
                    .isFree(isFree)
                    .build();
        }
        return MailboxInvitationResponse.builder()
                .isAllDay(false)
                .startsAt(event.utcStart())
                .endsAt(event.utcEnd())
                .isFree(isFree)
                .build();
    }

    private boolean isAutomatic(StalwartEmail email) {
        boolean isSubmittedBySystem = email.autoSubmitted() != null
                && !MailboxConstant.WRITTEN_BY_A_PERSON.equalsIgnoreCase(email.autoSubmitted().trim());
        // A header is the sender's own word that no person wrote this
        if (isSubmittedBySystem || email.listId() != null) {
            return true;
        }
        // Many systems set no header, so the address is looked at too
        for (StalwartEmailAddress sender : email.from()) {
            // The names such addresses usually begin with
            for (String automaticSender : MailboxConstant.AUTOMATIC_SENDERS) {
                // Capitals make no difference in an address
                if (sender.email() != null && sender.email().toLowerCase(Locale.ROOT).startsWith(automaticSender)) {
                    return true;
                }
            }
        }
        return false;
    }

    private List<MailboxAttachmentResponse> toAttachmentResponses(FoundMail mail) {
        List<MailboxAttachmentResponse> attachments = new ArrayList<>();
        // The files of a blocked mail are what could do the harm
        if (mail.isBlocked()) {
            return attachments;
        }
        // Each file under a name that is safe to save it with
        for (StalwartEmailPart file : MailFileListUtil.list(mail.email())) {
            attachments.add(MailboxAttachmentResponse.builder()
                    .id(file.blobId())
                    .name(MailFileNameUtil.clean(file.name()))
                    .contentType(MailFileNameUtil.cleanType(file.type()))
                    .size(file.size())
                    .build());
        }
        return attachments;
    }

    private MailboxKey selectOfferedSender(Optional<MailboxKey> sender) {
        // The user left that mailbox. They see the sender before they send, so it may be their own
        if (sender.isEmpty()) {
            return MailboxKey.OWN;
        }
        return sender.get();
    }

    private List<MailboxMessageSummaryResponse> toSummaryResponses(MailboxView view, OpenMailboxes mailboxes,
                                                                   List<StalwartEmail> emails) {
        List<MailboxMessageSummaryResponse> rows = new ArrayList<>();
        // In the order of the mail server, which is newest first
        for (StalwartEmail email : emails) {
            rows.add(toSummaryResponse(view.getMailbox(), mailboxes, view.getFolder(), email));
        }
        return rows;
    }

    private boolean isUnread(StalwartEmail email, boolean isOutgoing) {
        // What the user wrote themselves is never new to them
        return !isOutgoing && !email.hasKeyword(StalwartMailConstant.KEYWORD_SEEN);
    }

    private MailboxKey selectSharedMailbox(MailboxKey key) {
        // The user's own mailbox needs no name beside its mails
        if (key == MailboxKey.OWN) {
            return null;
        }
        return key;
    }

    private MailboxContactResponse selectContact(StalwartEmail email, boolean isOutgoing) {
        List<StalwartEmailAddress> otherSide = email.from();
        // A mail that was sent is shown with whom it went to
        if (isOutgoing) {
            otherSide = email.to();
        }
        // A draft may have no recipient yet, and a mail need not name its sender
        if (otherSide.isEmpty()) {
            return new MailboxContactResponse("", "");
        }
        return toContactResponse(otherSide.getFirst());
    }

    private List<MailboxContactResponse> toReplyResponse(FoundMail mail, boolean isOutgoing) {
        // The user is not led to answer somebody they blocked
        if (mail.isBlocked()) {
            return null;
        }
        return toContactResponses(MailRecipientUtil.findForReply(mail.email(), isOutgoing).to());
    }

    private MailboxReplyAllResponse toReplyAllResponse(FoundMail mail, OpenMailboxes mailboxes, boolean isOutgoing,
                                                       MailboxKey from) {
        // The same for everybody else that mail names
        if (mail.isBlocked()) {
            return null;
        }
        MailRecipients recipients = MailRecipientUtil.findForReplyAll(mailboxes, mail.email(), isOutgoing,
                mailboxes.accounts().get(from).name());
        return MailboxReplyAllResponse.builder()
                .to(toContactResponses(recipients.to()))
                .cc(toContactResponses(recipients.cc()))
                .build();
    }

    private MailboxAnswer selectAnswer(StalwartEmail email) {
        // An invitation is answered with a mark on its mail
        if (email.hasKeyword(MailboxConstant.KEYWORD_ACCEPTED)) {
            return MailboxAnswer.ACCEPTED;
        }
        // A refused invitation has a mark of its own
        if (email.hasKeyword(MailboxConstant.KEYWORD_DECLINED)) {
            return MailboxAnswer.DECLINED;
        }
        // The mail server marks a mail that was replied to by itself
        if (email.hasKeyword(MailboxConstant.KEYWORD_ANSWERED)) {
            return MailboxAnswer.REPLIED;
        }
        return null;
    }
}
