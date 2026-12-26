package com.korur.oba.apps.mail.validator;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.exception.ExceptionDomainOutboxError;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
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
 * @updated 2026-12-26
 */
@Component
@RequiredArgsConstructor
public class MailboxValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures a mail brings an invitation the user can answer.
     *
     * @param invitation the invitation, or empty when there is none
     * @param mail       the mail
     * @return the invitation
     * @throws NotFoundException NOT_INVITATION_FOUND when there is none
     */
    public MailInvitation ensureInvitation(Optional<MailInvitation> invitation, FoundMail mail) {
        // The web app offers an answer only where there is one, so this is a stale page
        if (invitation.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.INVITATION_NOT_FOUND, mail);
            throw new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
        }
        return invitation.get();
    }

    /**
     * Ensures the user's calendar has an event.
     *
     * @param event the event, or empty when the calendar does not have it
     * @param uid   the id every calendar knows it by
     * @return the event
     * @throws NotFoundException NOT_INVITATION_FOUND when it does not
     */
    public StalwartCalendarEvent ensureEvent(Optional<StalwartCalendarEvent> event, String uid) {
        // The user can have deleted it
        if (event.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.INVITATION_NOT_FOUND, uid);
            throw new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
        }
        return event.get();
    }

    /**
     * Ensures the user was invited to an event, so an answer is always their own.
     *
     * @param participant the event's own id of the user and what it says about them, or empty
     * @param eventId     the event
     * @return the participant
     * @throws NotFoundException NOT_INVITATION_FOUND when they were not
     */
    public Map.Entry<String, StalwartParticipant> ensureInvited(
            Optional<Map.Entry<String, StalwartParticipant>> participant, String eventId) {
        // The organizer can have taken them off
        if (participant.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.INVITATION_NOT_FOUND,
                    eventId);
            throw new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
        }
        return participant.get();
    }

    /**
     * Ensures an answer reached the calendar.
     *
     * @param isFound whether the calendar still had the event
     * @param eventId the event
     * @throws NotFoundException NOT_INVITATION_FOUND when it did not
     */
    public void ensureAnswered(boolean isFound, String eventId) {
        // The user can have deleted it a moment ago
        if (!isFound) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.INVITATION_NOT_FOUND,
                    eventId);
            throw new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
        }
    }

    /**
     * Ensures an answer that came back with an undo is one a calendar knows.
     *
     * @param answer the answer
     * @throws NotFoundException NOT_INVITATION_FOUND for anything else, which only a changed token has
     */
    public void ensureKnownAnswer(EventAnswer answer) {
        // The token went through the browser
        if (answer.uid() == null || !MailboxConstant.ONE_LINE.matcher(answer.uid()).matches() || answer.status() == null
                || !MailboxConstant.EVENT_ANSWERS.contains(answer.status())) {
            // Not the values, which can hold anything
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ANSWER_UNKNOWN);
            throw new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
        }
    }

    /**
     * Ensures there is a mail server, so the user learns that mail is off instead of getting an error.
     *
     * @param properties the mail server's settings
     * @throws ServiceUnavailableException UPS_MAIL_UNAVAILABLE while no server is set
     */
    public void ensureConfigured(StalwartProperties properties) {
        // Mail is off in every installation that sets no server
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
     * @return the user's own access token
     * @throws ForbiddenException SEC_SIGN_IN_REQUIRED for anything but the user's own sign-in
     */
    public Jwt ensureSignedInUser(Authentication authentication) {
        // Only a sign-in brings a token the mail server knows
        if (authentication instanceof JwtAuthenticationToken signIn) {
            return signIn.getToken();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SIGN_IN_REQUIRED);
        throw new ForbiddenException(ExceptionDomainMailError.SEC_SIGN_IN_REQUIRED);
    }

    /**
     * Ensures the access check of the request let a member through. Every mail endpoint asks for one, so a request
     * without is a mistake in Oba, and it never opens a mailbox.
     *
     * @param member what the access check left with the request, or null
     * @return the user in the active organization
     * @throws ForbiddenException SEC_NO_MAILBOX without a member
     */
    public OrganizationMember ensureMember(Object member) {
        // Without the member nobody knows whose mailbox it should be
        if (member instanceof OrganizationMember organizationMember) {
            return organizationMember;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MEMBER_UNKNOWN);
        throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
    }

    /**
     * Ensures a file is small enough to download.
     *
     * @param size the file's size in bytes
     * @throws ValidationException VAL_ATTACHMENT_TOO_LARGE above the limit
     */
    public void ensureFileSize(long size) {
        // The mail says how large the file is, so it is refused before it is fetched
        if (size > MailboxConstant.FILE_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ATTACHMENT_TOO_LARGE, size,
                    MailboxConstant.FILE_MAX_BYTES);
            throw new ValidationException(ExceptionDomainMailError.VAL_ATTACHMENT_TOO_LARGE);
        }
    }

    /**
     * Ensures an upload holds a file that is small enough to attach.
     *
     * @param file the file, or null when the request had none
     * @throws ValidationException  VAL_FILE_MISSING without a file
     * @throws ApplicationException FILE_TOO_LARGE as 413 above the limit, as the other uploads of Oba answer
     */
    public void ensureUploadableFile(MultipartFile file) {
        // Without its part the request holds nothing to attach
        if (file == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.FILE_MISSING);
            throw new ValidationException(ExceptionDomainMailError.VAL_FILE_MISSING);
        }
        // A request may be larger than its file, so the filter in front of it lets a little more through
        if (file.getSize() > MailboxConstant.FILE_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ATTACHMENT_TOO_LARGE,
                    file.getSize(), MailboxConstant.FILE_MAX_BYTES);
            throw new ApplicationException(HttpStatus.PAYLOAD_TOO_LARGE, ExceptionApiError.FILE_TOO_LARGE,
                    Map.of(MailboxConstant.FIELD_LIMIT_BYTES, MailboxConstant.FILE_MAX_BYTES));
        }
    }

    /**
     * Ensures a mail may be moved to a folder. Drafts and Sent say what a mail is, so nothing is moved into them.
     *
     * @param folder the folder asked for
     * @throws ValidationException VAL_FOLDER_NOT_ALLOWED for Drafts, Sent and the trash
     */
    public void ensureMoveTarget(MailboxFolder folder) {
        // A received mail in Sent would look like one the user wrote, and mail gets into the trash by deleting it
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
        // The web app does not list them, so somebody asked for one by its id
        if (mail.isBlocked()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.FILES_BLOCKED, mail);
            throw new ValidationException(ExceptionDomainMailError.VAL_FILES_BLOCKED);
        }
    }

    /**
     * Ensures a mail is not in the trash already. Deleting it once more would have to destroy it, which nothing brings
     * back; the mail server does that by itself after its own period.
     *
     * @param mail the mail to delete
     * @throws ValidationException VAL_ALREADY_DELETED when it is
     */
    public void ensureNotDeleted(FoundMail mail) {
        // Saying that it was deleted would let the user undo what they never did
        if (mail.folder() == MailboxFolder.TRASH) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ALREADY_DELETED, mail);
            throw new ValidationException(ExceptionDomainMailError.VAL_ALREADY_DELETED);
        }
    }

    /**
     * Ensures a reply leaves from an address the user still has. The user cannot choose it, so their personal one never
     * takes its place without a word.
     *
     * @param sender   the mailbox with that address, or empty
     * @param answered the mail that is answered
     * @return the mailbox
     * @throws ValidationException VAL_SENDER_NOT_ALLOWED when the user is no longer in it
     */
    public MailboxKey ensureSenderMailbox(Optional<MailboxKey> sender, FoundMail answered) {
        // The user wrote it from info and is not in info any more
        if (sender.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.REPLY_SENDER_GONE,
                    answered);
            throw new ValidationException(ExceptionDomainMailError.VAL_SENDER_NOT_ALLOWED);
        }
        return sender.get();
    }

    /**
     * Ensures the user may send from a mailbox.
     *
     * @param sender  the mail server's entry for its address, or empty when the user may not send from it
     * @param mailbox the mailbox
     * @return the sender
     * @throws ValidationException VAL_SENDER_NOT_ALLOWED when there is no entry
     */
    public StalwartIdentity ensureSender(Optional<StalwartIdentity> sender, MailboxKey mailbox) {
        // The mail server lists only the addresses this user may send from
        if (sender.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SENDER_NOT_ALLOWED,
                    mailbox);
            throw new ValidationException(ExceptionDomainMailError.VAL_SENDER_NOT_ALLOWED);
        }
        return sender.get();
    }

    /**
     * Ensures a mail about to be sent goes to real addresses, and at least one of them is in To.
     *
     * @param email the mail
     * @throws ValidationException VAL_RECIPIENT_INVALID when nobody is in To, or somebody has no address
     */
    public void ensureRecipients(StalwartNewEmail email) {
        // Cc alone is not enough
        boolean isValid = !email.to().isEmpty();
        // One wrong address is enough, because the mail goes to all or to none
        for (StalwartEmailAddress recipient : email.listRecipients()) {
            // A received mail can name somebody without an address
            isValid = isValid && recipient.email() != null
                    && MailboxConstant.ADDRESS.matcher(recipient.email()).matches();
        }
        // A draft may be incomplete, a mail that is sent may not
        if (!isValid) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.RECIPIENT_INVALID);
            throw new ValidationException(ExceptionDomainMailError.VAL_RECIPIENT_INVALID);
        }
    }

    /**
     * Ensures a mail or a draft is not for more people than one mail may go to.
     *
     * @param recipientCount how many addresses To and Cc have together
     * @throws ValidationException VAL_RECIPIENTS_TOO_MANY above the limit
     */
    public void ensureRecipientCount(int recipientCount) {
        // One wrong list must not reach hundreds of people
        if (recipientCount > MailboxConstant.RECIPIENTS_MAX_COUNT) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.RECIPIENTS_TOO_MANY,
                    recipientCount, MailboxConstant.RECIPIENTS_MAX_COUNT);
            throw new ValidationException(ExceptionDomainMailError.VAL_RECIPIENTS_TOO_MANY);
        }
    }

    /**
     * Ensures a mail to send has an id of its own, which is what keeps it from being sent twice.
     *
     * @param sendId the id the client made
     * @throws ValidationException VAL_SEND_ID_MISSING when there is none
     */
    public void ensureSendId(UUID sendId) {
        // Without it a second request would send the mail again
        if (sendId == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SEND_ID_MISSING);
            throw new ValidationException(ExceptionDomainMailError.VAL_SEND_ID_MISSING);
        }
    }

    /**
     * Ensures a file, or a mail with files, got its turn to go to the mail server.
     *
     * @param hasTurn   whether it did
     * @param accountId the user's own mailbox
     * @throws TooManyRequestsException API_TRANSFERS_BUSY when it did not; it says when to try again
     */
    public void ensureTurn(boolean hasTurn, String accountId) {
        // Nothing was passed on yet, so the web app can ask again without doing anything twice
        if (!hasTurn) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.TRANSFER_REFUSED,
                    accountId);
            throw new TooManyRequestsException(ExceptionDomainMailError.API_TRANSFERS_BUSY,
                    MailboxConstant.TRANSFER_RETRY_AFTER);
        }
    }

    /**
     * Ensures no other request is handing over the same mail right now.
     *
     * @param isOnly    whether this request is the only one
     * @param messageId the id the mail carries
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when another one is, because that one may still fail
     */
    public void ensureOnlyRequest(boolean isOnly, String messageId) {
        // Saying that it was sent would be a guess, so the web app asks again
        if (!isOnly) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SENDING_IN_HAND,
                    messageId);
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        }
    }

    /**
     * Ensures no earlier request may still be sending a mail.
     *
     * @param isSettled whether it is known what became of the earlier request, or there was none
     * @param messageId the id both requests carry
     * @throws BadGatewayException UPS_SENDING_UNCLEAR when the mail server may still be working on it
     */
    public void ensureSettled(boolean isSettled, String messageId) {
        // Sending it now could send it twice
        if (!isSettled) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SENDING_UNSETTLED,
                    messageId);
            throw new BadGatewayException(ExceptionDomainMailError.UPS_SENDING_UNCLEAR);
        }
    }

    /**
     * Ensures the mail server took a mail to send, or refused it for its addresses, which the answer names.
     *
     * @param sent    what the server answered
     * @param outside the addresses it does not send to
     * @throws ValidationException VAL_MAIL_NOT_SENT when it refused the mail for any other reason
     */
    public void ensureTaken(StalwartSentEmail sent, List<String> outside) {
        // The user can correct an address, but not what the server says otherwise
        if (sent.isRefused() && outside.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAIL_NOT_SENT,
                    sent.emailId());
            throw new ValidationException(ExceptionDomainMailError.VAL_MAIL_NOT_SENT);
        }
    }

    /**
     * Ensures the user can be told why nobody got a mail. A refusal that can be gone at the next try, such as a full
     * disk of the mail server, must not look like a wrong address.
     *
     * @param isExplained whether the mail went out, or the reason is an address or the limit
     * @param emailId     the mail
     * @throws ValidationException VAL_MAIL_NOT_SENT for any other reason
     */
    public void ensureExplained(boolean isExplained, String emailId) {
        // The user learns that it was not sent, and keeps the text
        if (!isExplained) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAIL_NOT_SENT, emailId);
            throw new ValidationException(ExceptionDomainMailError.VAL_MAIL_NOT_SENT);
        }
    }

    /**
     * Ensures a mail that is continued or replaced is a draft of the user's own.
     *
     * @param mail the mail
     * @throws NotFoundException NOT_MAIL_FOUND for any other mail
     */
    public void ensureOwnDraft(FoundMail mail) {
        // Continuing replaces the mail, which must never happen to a received or a sent one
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
        // A mailbox the user is not in is not there for them
        if (!mailboxes.accounts().containsKey(mailbox)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAILBOX_NOT_OPEN, mailbox);
            throw new NotFoundException(ExceptionDomainStalwartError.NOT_MAILBOX_FOUND);
        }
    }

    /**
     * Ensures an id led to a mail. Every way it can fail gives the same answer, so nobody learns whether an id
     * belongs to somebody else's mail.
     *
     * @param found  what the id led to, or empty
     * @param mailId the id the web app sent
     * @param <T>    a part of finding the mail: its place or the mail itself
     * @return what was found
     * @throws NotFoundException NOT_MAIL_FOUND when it led to nothing
     */
    public <T> T ensureMail(Optional<T> found, String mailId) {
        // One that was removed for good looks like one that never was, or is somebody else's; one in the bin is found
        if (found.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAIL_NOT_FOUND, mailId);
            throw new NotFoundException(ExceptionDomainMailError.NOT_MAIL_FOUND);
        }
        return found.get();
    }

    /**
     * Ensures a mail has the file that was asked for.
     *
     * @param found the file, or empty
     * @param mail  the mail
     * @return the file
     * @throws NotFoundException NOT_ATTACHMENT_FOUND when the mail has no such file
     */
    public StalwartEmailPart ensureAttachment(Optional<StalwartEmailPart> found, FoundMail mail) {
        // Also for a file of another mail of the same user
        if (found.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ATTACHMENT_NOT_FOUND, mail);
            throw new NotFoundException(ExceptionDomainMailError.NOT_ATTACHMENT_FOUND);
        }
        return found.get();
    }

    /**
     * Ensures the mail server still had the mail that was changed.
     *
     * @param isFound  whether it had the mail
     * @param location the mail
     * @throws NotFoundException NOT_MAIL_FOUND when it is gone
     */
    public void ensureChanged(boolean isFound, MailLocation location) {
        // Another mail program can destroy a mail between reading and changing it
        if (!isFound) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAIL_NOT_FOUND,
                    location.toMailId());
            throw new NotFoundException(ExceptionDomainMailError.NOT_MAIL_FOUND);
        }
    }

    /**
     * Ensures a mail was called back before it left.
     *
     * @param isInTime     whether the mail server canceled the sending
     * @param submissionId the sending
     * @throws NotFoundException NOT_CHANGE_FOUND when the mail is on its way
     */
    public void ensureCanceled(boolean isInTime, String submissionId) {
        // Putting the mail back would tell the user it was not sent
        if (!isInTime) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.SENDING_NOT_CANCELED,
                    submissionId);
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
    }

    /**
     * Ensures an undo put back every mail of the change.
     *
     * @param isAllRestored whether each of them went back
     * @param submissionId  the sending that was called back before, or null when the change sent nothing
     * @throws NotFoundException NOT_CHANGE_FOUND when a mail was moved or deleted since, and nothing was sent
     * @throws ConflictException STA_MAIL_NOT_RESTORED when the mail was called back, but did not go back
     */
    public void ensureAllRestored(boolean isAllRestored, String submissionId) {
        // Almost always nobody touched the mails meanwhile
        if (isAllRestored) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.CHANGE_NOT_UNDONE,
                submissionId);
        // Nothing was called back, so being too late is all there is to say
        if (submissionId == null) {
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
        // "Too late" would read as if the mail had gone out
        throw new ConflictException(ExceptionDomainMailError.STA_MAIL_NOT_RESTORED);
    }

    /**
     * Ensures there is a folder that can take the role the server refused a new folder for.
     *
     * @param folder the folder of the same name, when it has no role
     * @param role   the JMAP role
     * @return the folder
     * @throws BadGatewayException when the server neither creates the folder nor has one
     */
    public StalwartMailbox ensureFolder(Optional<StalwartMailbox> folder, String role) {
        // A mail has no place to go, and must not be told to be there
        if (folder.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.FOLDER_MISSING, role);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return folder.get();
    }

    /**
     * Ensures a change was undone.
     *
     * @param isRestored whether the server had the mail and the folders it was in
     * @param restore    what the change did
     * @throws NotFoundException NOT_CHANGE_FOUND when the mail or its earlier folder is gone
     */
    public void ensureRestored(boolean isRestored, MailRestore restore) {
        // A folder that was deleted since cannot take its mail back
        if (!isRestored) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.CHANGE_NOT_FOUND,
                    restore.mailId());
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
    }

    /**
     * Ensures a mail is still where a change put it, so undoing that change does not undo a later one.
     *
     * @param email   the mail as it is now, or empty
     * @param restore what the change did
     * @throws NotFoundException NOT_CHANGE_FOUND when the mail is gone or was moved again since
     */
    public void ensureStillThere(Optional<StalwartEmail> email, MailRestore restore) {
        // A change that moved nothing can be undone wherever the mail is now. One that is back already is fine too: the
        // undo may be sent again when it got stuck halfway
        boolean isMovedOn = email.isPresent() && restore.movedTo() != null
                && !email.get().mailboxIds().containsKey(restore.movedTo())
                && !email.get().mailboxIds().keySet().equals(Set.copyOf(restore.folderIds()));
        // Both are too late to undo, and the web app says the same for them
        if (email.isEmpty() || isMovedOn) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.CHANGE_NOT_FOUND,
                    restore.mailId());
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
    }

    /**
     * Ensures a page goes on after a mail of the mailbox it shows. That of another one says nothing about where.
     *
     * @param view   what is shown
     * @param before the mail the page goes on after, or null for the newest mails
     * @throws NotFoundException NOT_PAGE_START_FOUND for a mail of another mailbox
     */
    public void ensurePageStart(MailboxView view, String before) {
        // A mail's id begins with the mailbox it is in
        if (before != null && !before.startsWith(view.getMailbox().getValue() + MailLocation.SEPARATOR)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.PAGE_START_ELSEWHERE,
                    before, view);
            throw new NotFoundException(ExceptionDomainStalwartError.NOT_PAGE_START_FOUND);
        }
    }

    /**
     * Ensures a period is one a calendar shows, so that nobody asks for the events of years.
     *
     * @param from when it starts
     * @param to   when it ends
     * @throws ValidationException VAL_PERIOD_INVALID when it does not end after its start, or is too long
     */
    public void ensurePeriod(Instant from, Instant to) {
        // Every repeat of an event counts as one, so a long period can hold any number
        if (!to.isAfter(from) || Duration.between(from, to).compareTo(MailboxConstant.EVENT_PERIOD_MAX) > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.PERIOD_REFUSED, from, to);
            throw new ValidationException(ExceptionDomainMailError.VAL_PERIOD_INVALID);
        }
    }

    /**
     * Ensures a sign-in names the mailbox of the member it belongs to, letter by letter. The mail server believes
     * whatever address it finds in the token and even creates a mailbox for it, so this comes before the first call.
     *
     * @param mailbox    the mailbox in the token, or null
     * @param ownMailbox the mailbox that belongs to the member, or empty when they have none
     * @throws ForbiddenException SEC_NO_MAILBOX for a missing mailbox, or that of somebody else
     */
    public void ensureOwnMailbox(String mailbox, Optional<String> ownMailbox) {
        // A member without a mailbox opens none, whatever their token says
        if (ownMailbox.isEmpty() || !ownMailbox.get().equals(mailbox)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.MAILBOX_NOT_OWN,
                    ownMailbox.isPresent(), mailbox != null);
            throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
        }
    }

    /**
     * Ensures an organization has mailboxes. Without a domain nobody would get one, which must not look like a success.
     *
     * @param domain its domains, or empty
     * @throws ValidationException VAL_NO_MAIL_DOMAIN without a mail domain
     */
    public void ensureMailDomain(Optional<MailAccountDomain> domain) {
        if (domain.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.NO_DOMAIN);
            throw new ValidationException(ExceptionDomainMailError.VAL_NO_MAIL_DOMAIN);
        }
    }

    /**
     * Ensures Oba has the key to manage accounts with. Without it each one would fail, long after the administrator
     * was told that it runs.
     *
     * @param canManageAccounts whether the key is set
     * @throws ServiceUnavailableException UPS_MAIL_UNAVAILABLE without it
     */
    public void ensureManaged(boolean canManageAccounts) {
        if (!canManageAccounts) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.NOT_MANAGED);
            throw new ServiceUnavailableException(ExceptionDomainMailError.UPS_MAIL_UNAVAILABLE);
        }
    }

    /**
     * Ensures an account on the mail server is not somebody else's. No retry repairs that.
     *
     * @param stored whose account it is, or empty when Oba never opened it for anybody
     * @param userId the user who is to have it
     * @throws InternalProcessException INT_ACCOUNT_TAKEN for the account of another user
     */
    public void ensureAccountOwner(Optional<MailAccount> stored, UUID userId) {
        // One that Oba gave to nobody holds only mail that was sent to this address since it appeared
        if (stored.isPresent() && !userId.equals(stored.get().getUserId())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.ACCOUNT_OF_ANOTHER_USER,
                    userId, stored.get().getAccountId());
            throw new InternalProcessException(ExceptionDomainMailError.INT_ACCOUNT_TAKEN, null);
        }
    }

    /**
     * Ensures an outbox event is the one for mail accounts. Any other is a mistake no retry repairs.
     *
     * @param event the event
     * @throws InternalProcessException INT_UNSUPPORTED_EVENT_TYPE for any other
     */
    public void ensureMailAccountSync(OutboxEvent event) {
        if (event.getOutboxEventType() != OutboxEventType.MAIL_ACCOUNT_SYNC) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MailboxExceptionLogConstant.EVENT_UNSUPPORTED,
                    event.getId(), event.getOutboxEventType());
            throw new InternalProcessException(ExceptionDomainOutboxError.INT_UNSUPPORTED_EVENT_TYPE, null);
        }
    }
}
