package com.korur.oba.apps.mail.validator;

// 1. Framework-level
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;

/**
 * The checks of the Mail app.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailboxValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures there is a mail server, so the user learns that mail is off instead of getting an error.
     *
     * @param properties the mail server's settings
     * @throws ServiceUnavailableException UPS_MAIL_UNAVAILABLE while no server is set
     */
    public void ensureConfigured(StalwartProperties properties) {
        if (!properties.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAIL_NOT_CONFIGURED);
            throw new ServiceUnavailableException(ExceptionDomainMailError.UPS_MAIL_UNAVAILABLE);
        }
    }

    /**
     * Ensures the request carries the user's own sign-in, which is what opens their mailbox. An API token acts for
     * a user without it, and Oba has no other way into a mailbox.
     *
     * @param authentication how the request was authenticated, or null
     * @throws ForbiddenException SEC_SIGN_IN_REQUIRED for anything but the user's own sign-in
     */
    public void ensureSignedInUser(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SIGN_IN_REQUIRED);
            throw new ForbiddenException(ExceptionDomainMailError.SEC_SIGN_IN_REQUIRED);
        }
    }

    /**
     * Ensures a file is small enough to pass on.
     *
     * @param size the file's size in bytes
     * @throws ValidationException VAL_ATTACHMENT_TOO_LARGE above the limit
     */
    public void ensureFileSize(long size) {
        if (size > MailboxConstant.FILE_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ATTACHMENT_TOO_LARGE, size,
                    MailboxConstant.FILE_MAX_BYTES);
            throw new ValidationException(ExceptionDomainMailError.VAL_ATTACHMENT_TOO_LARGE);
        }
    }

    /**
     * Ensures a mail may be moved to a folder. Drafts and Sent say what a mail is, so nothing is moved into
     * them, and a mail gets into the bin by deleting it.
     *
     * @param folder the folder asked for
     * @throws ValidationException VAL_FOLDER_NOT_ALLOWED for Drafts, Sent and the bin
     */
    public void ensureMoveTarget(MailboxFolder folder) {
        if (folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT || folder == MailboxFolder.TRASH) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.FOLDER_NOT_ALLOWED, folder);
            throw new ValidationException(ExceptionDomainMailError.VAL_FOLDER_NOT_ALLOWED);
        }
    }

    /**
     * Ensures the files of a mail may be opened. Those of a blocked mail are what could do the harm.
     *
     * @param mail the mail
     * @throws ValidationException VAL_FILES_BLOCKED for a mail in Blocked, or one that was deleted there
     */
    public void ensureFilesOpen(FoundMail mail) {
        if (mail.isBlocked()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.FILES_BLOCKED, mail);
            throw new ValidationException(ExceptionDomainMailError.VAL_FILES_BLOCKED);
        }
    }

    /**
     * Ensures a mail is not in the bin already. Deleting it once more would have to destroy it, which nothing brings
     * back; the mail server does that by itself after its own period.
     *
     * @param mail the mail to delete
     * @throws ValidationException VAL_ALREADY_DELETED when it is
     */
    public void ensureNotDeleted(FoundMail mail) {
        if (mail.folder() == MailboxFolder.TRASH) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ALREADY_DELETED, mail);
            throw new ValidationException(ExceptionDomainMailError.VAL_ALREADY_DELETED);
        }
    }

    /**
     * Ensures a mail about to be sent goes to real addresses.
     *
     * @param recipients its recipients
     * @throws ValidationException VAL_RECIPIENT_INVALID when there is none, or one is no address
     */
    public void ensureRecipients(List<StalwartEmailAddress> recipients) {
        boolean isValid = !recipients.isEmpty();
        for (StalwartEmailAddress recipient : recipients) {
            isValid = isValid && recipient.email() != null
                    && MailboxConstant.ADDRESS.matcher(recipient.email()).matches();
        }
        if (!isValid) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.RECIPIENT_INVALID);
            throw new ValidationException(ExceptionDomainMailError.VAL_RECIPIENT_INVALID);
        }
    }

    /**
     * Ensures a mail to send has an id of its own, which is what keeps it from being sent twice.
     *
     * @param sendId the id the client made
     * @throws ValidationException VAL_SEND_ID_MISSING when there is none
     */
    public void ensureSendId(UUID sendId) {
        if (sendId == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SEND_ID_MISSING);
            throw new ValidationException(ExceptionDomainMailError.VAL_SEND_ID_MISSING);
        }
    }

    /**
     * Ensures a mail that is continued or replaced is a draft of the user's own.
     *
     * @param mail the mail
     * @throws NotFoundException NOT_MAIL_FOUND for any other mail
     */
    public void ensureOwnDraft(FoundMail mail) {
        if (mail.folder() != MailboxFolder.DRAFTS || mail.location().mailbox() != MailboxKey.OWN) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.DRAFT_NOT_FOUND, mail);
            throw new NotFoundException(ExceptionDomainMailError.NOT_MAIL_FOUND);
        }
    }

    /**
     * Ensures the user is in a mailbox.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mailbox   the mailbox asked for
     * @throws NotFoundException NOT_MAILBOX_FOUND when it is not among them
     */
    public void ensureOpen(OpenMailboxes mailboxes, MailboxKey mailbox) {
        if (!mailboxes.accounts().containsKey(mailbox)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAILBOX_NOT_OPEN, mailbox);
            throw new NotFoundException(ExceptionDomainStalwartError.NOT_MAILBOX_FOUND);
        }
    }

    /**
     * Ensures a sign-in names the mailbox of the member it belongs to, letter by letter. The mail server believes
     * whatever address it finds in the token and even creates a mailbox for it, so this comes before the first call.
     *
     * @param mailbox the mailbox in the token, or null
     * @param member  the user in the active organization
     * @param domain  the mail domains of that organization, or empty when it has none
     * @throws ForbiddenException SEC_NO_MAILBOX for a missing mailbox, or that of somebody else
     */
    public void ensureOwnMailbox(String mailbox, OrganizationMember member, Optional<MailAccountDomain> domain) {
        Optional<String> expected = Optional.empty();
        if (domain.isPresent()) {
            expected = domain.get().findMailbox(member.getUser().getEmail());
        }
        if (expected.isEmpty() || !expected.get().equals(mailbox)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAILBOX_NOT_OWN,
                    member.getUser().getId(), member.getOrganization().getId(), domain.isPresent(), mailbox != null);
            throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
        }
    }
}
