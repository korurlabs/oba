package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.List;
import java.util.Objects;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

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
                .isUnread(!isOutgoing && !email.keywords().containsKey(MailboxConstant.KEYWORD_SEEN))
                .answer(selectAnswer(email))
                .build();
    }

    private boolean isOutgoing(StalwartAccount account, MailboxFolder folder, StalwartEmail email) {
        // Drafts and Sent hold only what the user's side wrote
        if (folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT) {
            return true;
        }
        // A sent mail that was archived is still the user's own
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
        if (email.keywords().containsKey(MailboxConstant.KEYWORD_ACCEPTED)) {
            return MailboxAnswer.ACCEPTED;
        }
        // A refused invitation has a mark of its own
        if (email.keywords().containsKey(MailboxConstant.KEYWORD_DECLINED)) {
            return MailboxAnswer.DECLINED;
        }
        // The mail server marks a mail that was replied to by itself
        if (email.keywords().containsKey(MailboxConstant.KEYWORD_ANSWERED)) {
            return MailboxAnswer.REPLIED;
        }
        return null;
    }
}
