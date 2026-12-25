package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.util.MailEventUtil;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Reads the invitation in a mail and answers it in the user's own calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailInvitationHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailInvitationHelper.class);

    private final MailboxValidator mailboxValidator;
    private final StalwartCalendarClient stalwartCalendarClient;
    private final LoggingService loggingService;

    /**
     * Reads the invitation in a mail.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mail      the mail
     * @return the invitation; empty when there is none, it was called off, or it does not invite this user. A mail of
     *         a shared mailbox has none, because the calendar to answer from is a person's
     */
    public Optional<MailInvitation> find(OpenMailboxes mailboxes, FoundMail mail) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.INVITATION_READING, mail);
        // Its calendar file, if it is one of the user's own mails
        Optional<StalwartEmailPart> file = findCalendarFile(mail);
        // The invitation in that file, if this user can answer it
        Optional<MailInvitation> invitation = readInvitation(mailboxes, file);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.INVITATION_READ, mail,
                invitation.isPresent());
        return invitation;
    }

    /**
     * Tells whether the user has nothing else at the time of an event.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param event     the event
     * @param zone      the user's time zone, which says when their day begins
     * @return whether they are free
     */
    public boolean isFree(OpenMailboxes mailboxes, StalwartCalendarEvent event, ZoneId zone) {
        // When it starts and ends for this user
        Instant from = event.startsAt(zone);
        Instant until = event.endsAt(zone);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.TIME_CHECKING, from, until);
        // The server counts whole days in UTC, so it is asked for a day more on both sides
        List<StalwartCalendarEvent> events = stalwartCalendarClient.listEvents(mailboxes.accessToken(),
                mailboxes.ownAccountId(), from.minus(1, ChronoUnit.DAYS), until.plus(1, ChronoUnit.DAYS),
                MailboxConstant.EVENT_LIMIT);
        // One of them is enough to take the user's time
        boolean isFree = !hasOther(events, event, mailboxes.ownAddress(), zone);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.TIME_CHECKED, isFree);
        return isFree;
    }

    /**
     * Answers an invitation. The event is put in the calendar first when it is not there yet.
     *
     * @param mailboxes  the mailboxes the user's sign-in opened
     * @param invitation the invitation
     * @param status     the answer
     * @return the answer the user had given before, which undoes this one
     * @throws NotFoundException NOT_INVITATION_FOUND when the calendar does not have the user in it
     */
    public EventAnswer answer(OpenMailboxes mailboxes, MailInvitation invitation, String status) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.EVENT_ANSWERING, status);
        // The event in the user's own calendar
        StalwartCalendarEvent event = findOrAddEvent(mailboxes, invitation);
        // The user among its participants, with the answer so far
        Map.Entry<String, StalwartParticipant> user = mailboxValidator.ensureInvited(
                MailEventUtil.findParticipant(event, mailboxes.ownAddress()), event.id());
        // The mail server tells the organizer
        boolean isFound = stalwartCalendarClient.answerEvent(mailboxes.accessToken(), mailboxes.ownAccountId(),
                event.id(), user.getKey(), status);
        // Nobody was told about an event that is gone
        mailboxValidator.ensureAnswered(isFound, event.id());
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.EVENT_ANSWERED, event.id(),
                status);
        // A calendar need not say that nobody answered yet
        return new EventAnswer(event.uid(), Objects.requireNonNullElse(user.getValue().participationStatus(),
                MailboxConstant.EVENT_UNANSWERED));
    }

    /**
     * Gives an earlier answer again. It comes back from the web app, so it is only ever the user's own answer.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param answer    the event and the answer
     * @throws NotFoundException NOT_INVITATION_FOUND when the answer is none, or the calendar no longer has the event
     *                           with the user in it
     */
    public void restore(OpenMailboxes mailboxes, EventAnswer answer) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.ANSWER_RESTORING,
                answer.status());
        // Only what an undo of Oba can hold
        mailboxValidator.ensureKnownAnswer(answer);
        // The event in the user's own calendar
        StalwartCalendarEvent event = mailboxValidator.ensureEvent(stalwartCalendarClient.findEvent(
                mailboxes.accessToken(), mailboxes.ownAccountId(), answer.uid()), answer.uid());
        // The user among its participants
        Map.Entry<String, StalwartParticipant> user = mailboxValidator.ensureInvited(
                MailEventUtil.findParticipant(event, mailboxes.ownAddress()), event.id());
        // The mail server tells the organizer again
        boolean isFound = stalwartCalendarClient.answerEvent(mailboxes.accessToken(), mailboxes.ownAccountId(),
                event.id(), user.getKey(), answer.status());
        // Nobody was told about an event that is gone
        mailboxValidator.ensureAnswered(isFound, event.id());
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.ANSWER_RESTORED, event.id(),
                answer.status());
    }

    private StalwartCalendarEvent findOrAddEvent(OpenMailboxes mailboxes, MailInvitation invitation) {
        String uid = invitation.event().uid();
        Optional<StalwartCalendarEvent> event = stalwartCalendarClient.findEvent(mailboxes.accessToken(),
                mailboxes.ownAccountId(), uid);
        // The mail server adds an invitation by itself only when it trusts the sender
        if (event.isEmpty()) {
            stalwartCalendarClient.addInvitation(mailboxes.accessToken(), mailboxes.ownAccountId(),
                    invitation.blobId());
            // As the server saved it, with its own id of the user
            event = stalwartCalendarClient.findEvent(mailboxes.accessToken(), mailboxes.ownAccountId(), uid);
        }
        return mailboxValidator.ensureEvent(event, uid);
    }

    private Optional<StalwartEmailPart> findCalendarFile(FoundMail mail) {
        // Nobody can answer for a shared mailbox
        if (mail.location().mailbox() != MailboxKey.OWN) {
            return Optional.empty();
        }
        // Mail programs send the invitation along as a file
        for (StalwartEmailPart file : mail.email().attachments()) {
            // The file is foreign, so a huge one is not read
            if (MailboxConstant.TYPE_CALENDAR.equalsIgnoreCase(file.type())
                    && file.size() <= MailboxConstant.TEXT_MAX_BYTES) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    private Optional<MailInvitation> readInvitation(OpenMailboxes mailboxes, Optional<StalwartEmailPart> file) {
        // Most mails bring none
        if (file.isEmpty()) {
            return Optional.empty();
        }
        Optional<StalwartCalendarEvent> event = stalwartCalendarClient.readInvitation(mailboxes.accessToken(),
                mailboxes.ownAccountId(), file.get().blobId());
        // Only what this user can still answer
        if (event.isEmpty() || !MailEventUtil.isInvitationTo(event.get(), mailboxes.ownAddress())) {
            return Optional.empty();
        }
        return Optional.of(new MailInvitation(file.get().blobId(), event.get()));
    }

    private boolean hasOther(List<StalwartCalendarEvent> events, StalwartCalendarEvent event, String address,
                             ZoneId zone) {
        // The days around it are among them
        for (StalwartCalendarEvent other : events) {
            // The event itself can be in the calendar already
            boolean isOther = !Objects.equals(other.uid(), event.uid());
            // One that ends when the other starts leaves the user free
            if (isOther && MailEventUtil.isBusy(other, address)
                    && other.startsAt(zone).isBefore(event.endsAt(zone))
                    && other.endsAt(zone).isAfter(event.startsAt(zone))) {
                return true;
            }
        }
        return false;
    }
}
