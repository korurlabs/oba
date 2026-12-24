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
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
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

    private final StalwartMailClient stalwartMailClient;
    private final LoggingService loggingService;

    /**
     * Finds a mail with its text.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mailId    the id the web app sent
     * @return the mail, where it is and the folders around it
     * @throws NotFoundException NOT_MAIL_FOUND when the id means no mail of the user, or a deleted one
     */
    public FoundMail find(OpenMailboxes mailboxes, String mailId) {
        // The mailbox and the mail the id names, if it is one of the user's own mailboxes
        MailLocation location = locate(mailboxes, mailId);
        // The mail itself
        StalwartEmail email = stalwartMailClient.findEmail(mailboxes.accessToken(), location.accountId(),
                location.emailId(), MailboxConstant.TEXT_MAX_BYTES).orElseThrow(() -> refuse(mailId));
        // The folder it is in; a deleted mail is in none of them
        MailFolders folders = new MailFolders(stalwartMailClient.listMailboxes(mailboxes.accessToken(),
                location.accountId()));
        MailboxFolder folder = folders.findFolderOf(email).orElseThrow(() -> refuse(mailId));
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
        return findLocation(mailboxes, mailId).orElseThrow(() -> refuse(mailId));
    }

    private Optional<MailLocation> findLocation(OpenMailboxes mailboxes, String mailId) {
        for (Map.Entry<MailboxKey, StalwartAccount> mailbox : mailboxes.accounts().entrySet()) {
            String prefix = mailbox.getKey().getValue() + MailLocation.SEPARATOR;
            if (mailId.startsWith(prefix)
                    && MailboxConstant.SERVER_ID.matcher(mailId.substring(prefix.length())).matches()) {
                return Optional.of(new MailLocation(mailbox.getKey(), mailbox.getValue().id(),
                        mailId.substring(prefix.length())));
            }
        }
        return Optional.empty();
    }

    private NotFoundException refuse(String mailId) {
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.MAIL_NOT_FOUND, mailId);
        return new NotFoundException(ExceptionDomainMailError.NOT_MAIL_FOUND);
    }
}
