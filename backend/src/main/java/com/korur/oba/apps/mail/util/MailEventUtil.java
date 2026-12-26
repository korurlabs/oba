package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;

/**
 * Tells what an event of a calendar means for the user.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailEventUtil {

    private MailEventUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Finds the user among those who were invited to an event, which its organizer was not.
     *
     * @param event   the event
     * @param address the user's own address
     * @return the event's own id of them and what it says about them, or empty when they were not invited
     */
    public static Optional<Map.Entry<String, StalwartParticipant>> findParticipant(StalwartCalendarEvent event,
                                                                                   String address) {
        // Its organizer is among those the event names, and was not invited by anybody
        return selectInvited(event, address);
    }

    /**
     * Finds the calendar file of a mail, which is how mail programs send an invitation along.
     *
     * @param email the mail with its files
     * @return the file, or empty when there is none small enough to read
     */
    public static Optional<StalwartEmailPart> findCalendarFile(StalwartEmail email) {
        // The first one is the invitation
        return selectCalendarFile(email.attachments());
    }

    /**
     * Tells whether an event read from a mail asks the user to come.
     *
     * @param event   the event
     * @param address the user's own address
     * @return whether they can answer it
     */
    public static boolean isInvitationTo(StalwartCalendarEvent event, String address) {
        // Only somebody who was invited can answer
        boolean isInvited = findParticipant(event, address).isPresent();
        // Nobody answers a meeting that is off
        boolean isHeld = isHeld(event);
        // The mail can also carry the answer of somebody else
        return isQuestion(event, isInvited, isHeld);
    }

    /**
     * Tells whether an event of the user's calendar takes place for them.
     *
     * @param event   the event
     * @param address the user's own address
     * @return false when they declined, when it was called off, and when it has no time
     */
    public static boolean isAttended(StalwartCalendarEvent event, String address) {
        // What the user answered, if they were invited
        Optional<Map.Entry<String, StalwartParticipant>> user = findParticipant(event, address);
        // One that was called off takes place for nobody
        boolean isHeld = isHeld(event);
        // The user can have declined it
        return isComing(user, isHeld);
    }

    /**
     * Tells whether an event of the user's calendar takes their time.
     *
     * @param event   the event
     * @param address the user's own address
     * @return whether it does
     */
    public static boolean isBusy(StalwartCalendarEvent event, String address) {
        // One the user does not go to takes no time
        boolean isAttended = isAttended(event, address);
        // Nor does a note such as a birthday
        return takesTime(event, isAttended);
    }

    /**
     * Tells whether an event with a time has a part in a period.
     *
     * @param event the event
     * @param from  when the period starts
     * @param to    when it ends, which is no part of it
     * @param zone  the user's time zone, which says when an event of whole days begins
     * @return whether it does
     */
    public static boolean isWithin(StalwartCalendarEvent event, Instant from, Instant to, ZoneId zone) {
        // When it starts and ends for this user
        Instant start = event.startsAt(zone);
        Instant end = event.endsAt(zone);
        // Some of it lies between the start and the end of the period
        return hasPartIn(start, end, from, to);
    }

    private static Optional<StalwartEmailPart> selectCalendarFile(List<StalwartEmailPart> files) {
        // Among the other files of the mail
        for (StalwartEmailPart file : files) {
            // The file is foreign, so a huge one is not read
            if (MailboxConstant.TYPE_CALENDAR.equalsIgnoreCase(file.type())
                    && file.size() <= MailboxConstant.TEXT_MAX_BYTES) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    private static Optional<Map.Entry<String, StalwartParticipant>> selectInvited(StalwartCalendarEvent event,
                                                                                 String address) {
        // One after the other, until the user is found
        for (Map.Entry<String, StalwartParticipant> participant : event.participants().entrySet()) {
            boolean isOrganizer = Boolean.TRUE.equals(participant.getValue().roles()
                    .get(MailboxConstant.EVENT_ORGANIZER));
            // Capitals make no difference in an address
            if (!isOrganizer && participant.getValue().address().equalsIgnoreCase(address)) {
                return Optional.of(participant);
            }
        }
        return Optional.empty();
    }

    private static boolean isQuestion(StalwartCalendarEvent event, boolean isInvited, boolean isHeld) {
        // The answer of a participant to the organizer comes as a calendar file too
        boolean isRequest = MailboxConstant.EVENT_REQUEST.equalsIgnoreCase(event.method());
        // Every calendar finds the event by this id, so without it there is nothing to answer
        boolean isKnown = event.uid() != null && !event.uid().isBlank();
        return isRequest && isKnown && isInvited && isHeld;
    }

    private static boolean isComing(Optional<Map.Entry<String, StalwartParticipant>> user, boolean isHeld) {
        // The user said that they do not come
        if (user.isPresent()
                && MailboxConstant.EVENT_DECLINED.equals(user.get().getValue().participationStatus())) {
            return false;
        }
        return isHeld;
    }

    private static boolean takesTime(StalwartCalendarEvent event, boolean isAttended) {
        // The calendar can mark an event as free
        return isAttended && !MailboxConstant.EVENT_FREE.equals(event.freeBusyStatus());
    }

    private static boolean hasPartIn(Instant start, Instant end, Instant from, Instant to) {
        // A period without a length is the instant it starts at, and what starts then has a part in it
        boolean isBegun = start.isBefore(to) || start.equals(from);
        // One that ends when the period starts is over; one without a duration counts where it starts
        boolean isOver = start.isBefore(from) && !end.isAfter(from);
        return isBegun && !isOver;
    }

    private static boolean isHeld(StalwartCalendarEvent event) {
        // An event without a time is only a note, and one that was called off stays in the calendar
        return event.utcStart() != null && event.utcEnd() != null
                && !MailboxConstant.EVENT_CANCELLED.equals(event.status());
    }
}
