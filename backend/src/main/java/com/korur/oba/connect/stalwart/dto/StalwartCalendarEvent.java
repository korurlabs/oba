package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

/**
 * An event of a calendar, or one read from an invitation, with the fields Oba reads.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id               the server's id; null for one read from an invitation
 * @param uid              the id every participant's calendar knows the event by
 * @param title            its title
 * @param description      its notes
 * @param method           what a calendar file is for, such as request or reply; null for an event of a calendar
 * @param utcStart         when it starts
 * @param utcEnd           when it ends
 * @param start            the date and time it starts on the clock of its own time zone
 * @param duration         how long it takes; nothing when it does not say
 * @param showWithoutTime  whether it takes whole days, or null
 * @param status           confirmed, cancelled or tentative
 * @param freeBusyStatus   free or busy
 * @param locations        its rooms and addresses, or null
 * @param virtualLocations its online meetings, or null
 * @param participants     who takes part, by the event's own ids; or null
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StalwartCalendarEvent(
        String id,
        String uid,
        String title,
        String description,
        String method,
        Instant utcStart,
        Instant utcEnd,
        LocalDateTime start,
        StalwartDuration duration,
        Boolean showWithoutTime,
        String status,
        String freeBusyStatus,
        Map<String, StalwartEventLocation> locations,
        Map<String, StalwartEventLocation> virtualLocations,
        Map<String, StalwartParticipant> participants
) {

    public StalwartCalendarEvent {
        // The server leaves out what is empty
        if (locations == null) {
            locations = Map.of();
        }
        if (virtualLocations == null) {
            virtualLocations = Map.of();
        }
        if (participants == null) {
            participants = Map.of();
        }
        if (duration == null) {
            duration = StalwartDuration.parse(null);
        }
        // Another program can have written one that ends after all time, so it is refused here
        if (start != null) {
            start.plus(duration.days()).plusDays(1);
        }
    }

    /**
     * Tells whether the event takes whole days, which have a date and no time.
     *
     * @return whether it does
     */
    public boolean isAllDay() {
        return start != null && Boolean.TRUE.equals(showWithoutTime);
    }

    /**
     * Returns the last day of an event that takes whole days.
     *
     * @return the day, which is the first one for an event of one day
     */
    public LocalDate lastDay() {
        // The date on the clock of the event's own time zone
        LocalDate firstDay = start.toLocalDate();
        // The end itself is no part of the event
        LocalDate lastDay = firstDay.plus(duration.days()).minusDays(1);
        // An event without a duration takes one day
        return selectLater(firstDay, lastDay);
    }

    /**
     * Tells when the event starts for somebody. A whole day starts at their own midnight.
     *
     * @param zone their time zone
     * @return the instant
     */
    public Instant startsAt(ZoneId zone) {
        // Their midnight, or the instant it has for everybody
        return selectStart(zone);
    }

    /**
     * Tells when the event ends for somebody.
     *
     * @param zone their time zone
     * @return the first instant after the event
     */
    public Instant endsAt(ZoneId zone) {
        // Their midnight, or the instant it has for everybody
        return selectEnd(zone);
    }

    private Instant selectStart(ZoneId zone) {
        // Whole days have a date only
        if (isAllDay()) {
            return start.toLocalDate().atStartOfDay(zone).toInstant();
        }
        return utcStart;
    }

    private Instant selectEnd(ZoneId zone) {
        // The last day belongs to the event until its midnight
        if (isAllDay()) {
            return lastDay().plusDays(1).atStartOfDay(zone).toInstant();
        }
        return utcEnd;
    }

    private LocalDate selectLater(LocalDate firstDay, LocalDate lastDay) {
        // Nothing ends before it starts
        if (lastDay.isBefore(firstDay)) {
            return firstDay;
        }
        return lastDay;
    }
}
