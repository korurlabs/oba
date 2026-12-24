package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.time.Instant;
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
 * @param utcStart         when it starts
 * @param utcEnd           when it ends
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
        Instant utcStart,
        Instant utcEnd,
        String status,
        String freeBusyStatus,
        Map<String, Object> locations,
        Map<String, Object> virtualLocations,
        Map<String, StalwartParticipant> participants
) {

    public StalwartCalendarEvent {
        if (locations == null) {
            locations = Map.of();
        }
        if (virtualLocations == null) {
            virtualLocations = Map.of();
        }
        if (participants == null) {
            participants = Map.of();
        }
    }
}
