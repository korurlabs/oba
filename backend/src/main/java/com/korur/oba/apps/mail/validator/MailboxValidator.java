package com.korur.oba.apps.mail.validator;

// 1. Framework-level
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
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
        // The mail server says how large a file is before it is fetched
        if (size > MailboxConstant.FILE_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ATTACHMENT_TOO_LARGE, size,
                    MailboxConstant.FILE_MAX_BYTES);
            throw new ValidationException(ExceptionDomainMailError.VAL_ATTACHMENT_TOO_LARGE);
        }
    }

    /**
     * Ensures a mail may be moved to a folder. Drafts and Sent say what a mail is, so nothing is moved into them.
     *
     * @param folder the folder asked for
     * @throws ValidationException VAL_FOLDER_NOT_ALLOWED for Drafts and Sent
     */
    public void ensureMoveTarget(MailboxFolder folder) {
        if (folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.FOLDER_NOT_ALLOWED, folder);
            throw new ValidationException(ExceptionDomainMailError.VAL_FOLDER_NOT_ALLOWED);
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
        // A mailbox the user is not in is not there for them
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
