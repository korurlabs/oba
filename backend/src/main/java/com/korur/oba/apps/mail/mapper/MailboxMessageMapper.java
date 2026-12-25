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
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.util.MailBlockUtil;
import com.korur.oba.apps.mail.util.MailFileListUtil;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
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
     * @param view    what is shown
     * @param account the mail server's account of the view's mailbox
     * @param emails  the mails, newest first, with one more than the page holds when there are older ones
     * @param limit   the most mails of the page
     * @return the page
     */
    public MailboxMessagePageResponse toPageResponse(MailboxView view, StalwartAccount account,
                                                     List<StalwartEmail> emails, int limit) {
        // The rows, without the mail that only shows that there are older ones
        List<StalwartEmail> shown = emails.subList(0, Math.min(limit, emails.size()));
        return new MailboxMessagePageResponse(toSummaryResponses(view, account, shown), emails.size() > limit);
    }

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
        // Whose mail it is decides who is shown beside it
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
                .isUnread(isUnread(email, isOutgoing))
                .blocked(MailBlockUtil.isBlocked(folder, email))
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
        // The user's own address in that mailbox tells sent mail from received mail
        StalwartAccount account = mailboxes.accounts().get(mail.location().mailbox());
        // Its row in a list, and what is inside it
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
        // Dates or instants, never both
        return buildInvitation(event, isFree);
    }

    private MailboxInvitationResponse buildInvitation(StalwartCalendarEvent event, boolean isFree) {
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

    private MailboxKey findSender(StalwartEmail email, OpenMailboxes mailboxes) {
        // The mailbox with the address the mail is from
        for (StalwartEmailAddress sender : email.from()) {
            // The user's own one and the shared ones they are in
            for (Map.Entry<MailboxKey, StalwartAccount> mailbox : mailboxes.accounts().entrySet()) {
                // Capitals make no difference in an address
                if (mailbox.getValue().name().equalsIgnoreCase(sender.email())) {
                    return mailbox.getKey();
                }
            }
        }
        return MailboxKey.OWN;
    }

    private List<MailboxMessageSummaryResponse> toSummaryResponses(MailboxView view, StalwartAccount account,
                                                                   List<StalwartEmail> emails) {
        List<MailboxMessageSummaryResponse> rows = new ArrayList<>();
        // In the order of the mail server, which is newest first
        for (StalwartEmail email : emails) {
            rows.add(toSummaryResponse(view.getMailbox(), account, view.getFolder(), email));
        }
        return rows;
    }

    private boolean isUnread(StalwartEmail email, boolean isOutgoing) {
        // What the user wrote themselves is never new to them
        return !isOutgoing && !email.hasKeyword(MailboxConstant.KEYWORD_SEEN);
    }

    private boolean isOutgoing(StalwartAccount account, MailboxFolder folder, StalwartEmail email) {
        // Drafts and Sent hold only what the user's side wrote
        if (folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT) {
            return true;
        }
        // Anybody can write the user's address as the sender, so what arrived here was received
        boolean isMixed = folder == MailboxFolder.ARCHIVE || folder == MailboxFolder.TRASH;
        // Only received mail gets into Blocked
        if (!isMixed || MailBlockUtil.isBlocked(folder, email)) {
            return false;
        }
        // A sent mail that was archived or deleted is still the user's own
        return !email.from().isEmpty() && account.name().equalsIgnoreCase(email.from().getFirst().email());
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
        StalwartEmailAddress contact = otherSide.getFirst();
        String address = Objects.requireNonNullElse(contact.email(), "");
        // Without a name the address is all there is to show
        if (contact.name() == null || contact.name().isBlank()) {
            return new MailboxContactResponse(address, address);
        }
        return new MailboxContactResponse(contact.name(), address);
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
