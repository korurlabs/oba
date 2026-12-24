package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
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

    private final StalwartMailClient stalwartMailClient;
    private final StalwartCalendarClient stalwartCalendarClient;
    private final LoggingService loggingService;

    /**
     * Reads the invitation in a mail.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mail      the mail
     * @return the invitation; empty when there is none, it was called off, or it does not invite this user. A mail of
     *         a shared mailbox has none, because the calendar to answer from is a person's, and neither has a blocked
     *         mail, whose sender must get no answer
     */
    public Optional<MailInvitation> find(OpenMailboxes mailboxes, FoundMail mail) {
        // Its calendar file, if it is one of the user's own mails and not a dangerous one
        Optional<StalwartEmailPart> file = Optional.empty();
        if (mail.location().mailbox() == MailboxKey.OWN && !mail.isBlocked()) {
            file = findCalendarFile(mail.email());
        }
        if (file.isEmpty()) {
            return Optional.empty();
        }
        Optional<StalwartCalendarEvent> event = stalwartCalendarClient.readInvitation(mailboxes.accessToken(),
                mailboxes.ownAccountId(), file.get().blobId());
        // Only what this user can still answer; the answer of a participant to the organizer comes as a file too
        if (event.isEmpty() || !MailboxConstant.EVENT_REQUEST.equalsIgnoreCase(event.get().method())
                || !isOpen(event.get()) || event.get().uid() == null || event.get().uid().isBlank()
                || findParticipant(event.get(), mailboxes.ownAddress()).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MailInvitation(file.get().blobId(), event.get()));
    }

    /**
     * Finds the mails in the user's own mailbox that invited them to events. The server cannot search calendar files,
     * so it looks for the title, which the programs that send invitations put in the subject, and reads the files.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param events    the events they were invited to
     * @return the web app's id of the newest such mail by the uid of the event; without those that are not found
     */
    public Map<String, String> findMails(OpenMailboxes mailboxes, List<StalwartCalendarEvent> events) {
        Set<String> titles = new LinkedHashSet<>();
        for (StalwartCalendarEvent event : events) {
            if (event.title() != null && !event.title().isBlank()) {
                titles.add(event.title().trim());
            }
        }
        Map<String, String> mailIds = new HashMap<>();
        if (titles.isEmpty()) {
            return mailIds;
        }
        Map<String, String> emailIdsByFile = new LinkedHashMap<>();
        for (StalwartEmail email : stalwartMailClient.findEmailsBySubject(mailboxes.accessToken(),
                mailboxes.ownAccountId(), titles, MailboxConstant.INVITATION_MAIL_LIMIT)) {
            Optional<StalwartEmailPart> file = findCalendarFile(email);
            // The same file in two mails has one id, and the newest mail comes first
            if (file.isPresent()) {
                emailIdsByFile.putIfAbsent(file.get().blobId(), email.id());
            }
        }
        List<String> files = new ArrayList<>(emailIdsByFile.keySet());
        Map<String, String> uids = stalwartCalendarClient.readInvitedEvents(mailboxes.accessToken(),
                mailboxes.ownAccountId(), files);
        for (String file : files) {
            if (uids.containsKey(file)) {
                mailIds.putIfAbsent(uids.get(file), new MailLocation(MailboxKey.OWN, mailboxes.ownAccountId(),
                        emailIdsByFile.get(file)).toMailId());
            }
        }
        return mailIds;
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
        Instant from = event.startsAt(zone);
        Instant until = event.endsAt(zone);
        // The server counts whole days in UTC, so it is asked for a day more on both sides
        for (StalwartCalendarEvent other : stalwartCalendarClient.listEvents(mailboxes.accessToken(),
                mailboxes.ownAccountId(), from.minus(1, ChronoUnit.DAYS), until.plus(1, ChronoUnit.DAYS),
                MailboxConstant.EVENT_LIMIT)) {
            boolean isSame = Objects.equals(other.uid(), event.uid());
            if (!isSame && !MailboxConstant.EVENT_FREE.equals(other.freeBusyStatus()) && isOpen(other)
                    && other.startsAt(zone).isBefore(until) && other.endsAt(zone).isAfter(from)
                    && !isDeclined(other, mailboxes.ownAddress())) {
                return false;
            }
        }
        return true;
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
        // The event in the user's own calendar
        StalwartCalendarEvent event = findOrAddEvent(mailboxes, invitation);
        // The user among its participants, with the answer so far
        Map.Entry<String, StalwartParticipant> user = findParticipant(event, mailboxes.ownAddress())
                .orElseThrow(this::refuse);
        EventAnswer earlier = new EventAnswer(event.uid(), Objects.requireNonNullElse(
                user.getValue().participationStatus(), MailboxConstant.EVENT_UNANSWERED));
        // Answer it; the mail server tells the organizer
        give(mailboxes, event.id(), user.getKey(), status);
        return earlier;
    }

    /**
     * Gives an earlier answer again. It comes back from the client, so it is only ever the user's own answer.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param answer    the event and the answer
     * @throws NotFoundException NOT_INVITATION_FOUND when the calendar no longer has the event with the user in it
     */
    public void restore(OpenMailboxes mailboxes, EventAnswer answer) {
        if (answer.uid() == null || answer.status() == null
                || !MailboxConstant.EVENT_ANSWERS.contains(answer.status())) {
            throw refuse();
        }
        StalwartCalendarEvent event = stalwartCalendarClient.findEvent(mailboxes.accessToken(),
                mailboxes.ownAccountId(), answer.uid()).orElseThrow(this::refuse);
        Map.Entry<String, StalwartParticipant> user = findParticipant(event, mailboxes.ownAddress())
                .orElseThrow(this::refuse);
        give(mailboxes, event.id(), user.getKey(), answer.status());
    }

    /**
     * Finds the user among those who were invited to an event, which its organizer was not.
     *
     * @param event   the event
     * @param address the user's own address
     * @return the event's own id of them and what it says about them
     */
    public Optional<Map.Entry<String, StalwartParticipant>> findParticipant(StalwartCalendarEvent event,
                                                                            String address) {
        for (Map.Entry<String, StalwartParticipant> participant : event.participants().entrySet()) {
            boolean isOrganizer = Boolean.TRUE.equals(participant.getValue().roles()
                    .get(MailboxConstant.EVENT_ORGANIZER));
            if (!isOrganizer && participant.getValue().address().equalsIgnoreCase(address)) {
                return Optional.of(participant);
            }
        }
        return Optional.empty();
    }

    private void give(OpenMailboxes mailboxes, String eventId, String participantId, String status) {
        boolean isFound = stalwartCalendarClient.answerEvent(mailboxes.accessToken(), mailboxes.ownAccountId(),
                eventId, participantId, status);
        if (!isFound) {
            throw refuse();
        }
    }

    private Optional<StalwartEmailPart> findCalendarFile(StalwartEmail email) {
        for (StalwartEmailPart file : email.attachments()) {
            if (MailboxConstant.TYPE_CALENDAR.equalsIgnoreCase(file.type())
                    && file.size() <= MailboxConstant.TEXT_MAX_BYTES) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    private boolean isOpen(StalwartCalendarEvent event) {
        return event.utcStart() != null && event.utcEnd() != null
                && !MailboxConstant.EVENT_CANCELLED.equals(event.status());
    }

    private boolean isDeclined(StalwartCalendarEvent event, String address) {
        Optional<Map.Entry<String, StalwartParticipant>> user = findParticipant(event, address);
        return user.isPresent()
                && MailboxConstant.EVENT_DECLINED.equals(user.get().getValue().participationStatus());
    }

    private StalwartCalendarEvent findOrAddEvent(OpenMailboxes mailboxes, MailInvitation invitation) {
        Optional<StalwartCalendarEvent> event = stalwartCalendarClient.findEvent(mailboxes.accessToken(),
                mailboxes.ownAccountId(), invitation.event().uid());
        if (event.isPresent()) {
            return event.get();
        }
        // The mail server adds an invitation by itself only when it trusts the sender
        stalwartCalendarClient.addInvitation(mailboxes.accessToken(), mailboxes.ownAccountId(), invitation.blobId());
        return stalwartCalendarClient.findEvent(mailboxes.accessToken(), mailboxes.ownAccountId(),
                invitation.event().uid()).orElseThrow(this::refuse);
    }

    private NotFoundException refuse() {
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.INVITATION_NOT_FOUND);
        return new NotFoundException(ExceptionDomainMailError.NOT_INVITATION_FOUND);
    }
}
