package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Finds the mail an id of the web app means, among the mailboxes the user's sign-in opened. Every way it can fail
 * gives the same answer, so nobody learns whether an id belongs to somebody else's mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailLocator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailLocator.class);

    private final MailboxValidator mailboxValidator;
    private final StalwartMailClient stalwartMailClient;
    private final LoggingService loggingService;

    /**
     * Finds a mail, without its text.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mailId    the id the web app sent
     * @return the mail, where it is and the folders around it
     * @throws NotFoundException NOT_MAIL_FOUND when the id means no mail of the user, or a deleted one
     */
    public FoundMail find(OpenMailboxes mailboxes, String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_FINDING, mailId);
        // The mailbox and the mail the id names, if it is one of the user's own mailboxes
        MailLocation location = locate(mailboxes, mailId);
        // The mail itself
        StalwartEmail email = mailboxValidator.ensureMail(stalwartMailClient.findEmail(mailboxes.accessToken(),
                location.accountId(), location.emailId()), mailId);
        // The folders of that mailbox
        MailFolders folders = new MailFolders(stalwartMailClient.listMailboxes(mailboxes.accessToken(),
                location.accountId()));
        // The first folder of the menu that has it; a deleted mail is in none
        MailboxFolder folder = mailboxValidator.ensureMail(folders.findFolderOf(email), mailId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_FOUND, mailId, folder);
        return new FoundMail(location, folder, folders, email);
    }

    /**
     * Reads which mailbox and which mail an id names, without asking whether the mail is there.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mailId    the id the web app sent
     * @return the mailbox and the mail server's id of the mail
     * @throws NotFoundException NOT_MAIL_FOUND when the id names none of these mailboxes
     */
    public MailLocation locate(OpenMailboxes mailboxes, String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_LOCATING, mailId);
        // Any other id gets the answer for a mail that is not there
        MailLocation location = mailboxValidator.ensureMail(findLocation(mailboxes, mailId), mailId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_LOCATED, mailId,
                location.mailbox());
        return location;
    }

    /**
     * Finds the draft a mail continues.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param draftId   the draft's id, or null for a mail that was never saved
     * @return the draft, or empty for a mail that was never saved
     * @throws NotFoundException NOT_MAIL_FOUND when the id means no draft of the user's own
     */
    public Optional<FoundMail> findDraft(OpenMailboxes mailboxes, String draftId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.DRAFT_FINDING, draftId);
        // Any other mail would be lost, because the new text takes its place
        Optional<FoundMail> draft = selectDraft(mailboxes, draftId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.DRAFT_FOUND, draftId,
                draft.isPresent());
        return draft;
    }

    private Optional<FoundMail> selectDraft(OpenMailboxes mailboxes, String draftId) {
        // Most mails are written in one go
        if (draftId == null) {
            return Optional.empty();
        }
        FoundMail draft = find(mailboxes, draftId);
        mailboxValidator.ensureOwnDraft(draft);
        return Optional.of(draft);
    }

    private Optional<MailLocation> findLocation(OpenMailboxes mailboxes, String mailId) {
        // Only the mailboxes that are open for this user, so an id cannot name another one
        for (Map.Entry<MailboxKey, StalwartAccount> mailbox : mailboxes.accounts().entrySet()) {
            String prefix = mailbox.getKey().getValue() + MailLocation.SEPARATOR;
            // What follows the mailbox goes to the mail server, so it has to look like an id of it
            if (mailId.startsWith(prefix)
                    && MailboxConstant.SERVER_ID.matcher(mailId.substring(prefix.length())).matches()) {
                return Optional.of(new MailLocation(mailbox.getKey(), mailbox.getValue().id(),
                        MailLocation.readEmailId(mailId)));
            }
        }
        return Optional.empty();
    }
}
