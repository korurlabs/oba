package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.response.MailboxEventInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.enums.MailboxEventPlace;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.util.MailEventUtil;
import com.korur.oba.apps.mail.util.MailHeaderTextUtil;
import com.korur.oba.apps.mail.util.MailLinkUtil;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEventLocation;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;

/**
 * Maps the mail server's events to the ones the web app shows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
public class MailboxEventMapper {

    /**
     * Maps an event.
     *
     * @param event      the event
     * @param ownAddress the user's own address
     * @param mailId     the mail that invited the user, or null when there is none
     * @return the event as the user sees it
     */
    public MailboxEventResponse toResponse(StalwartCalendarEvent event, String ownAddress, String mailId) {
        // What the event says about the user, if they were invited
        Optional<Map.Entry<String, StalwartParticipant>> user = MailEventUtil.findParticipant(event, ownAddress);
        // Whole days have dates and other events have instants, never both
        return MailboxEventResponse.builder()
                .id(event.id())
                .title(Objects.requireNonNullElse(event.title(), ""))
                .isAllDay(event.isAllDay())
                .startsAt(selectStart(event))
                .endsAt(selectEnd(event))
                .startDate(selectFirstDay(event))
                .endDate(selectLastDay(event))
                .place(selectPlace(event))
                .placeName(selectPlaceName(event))
                .joinUrl(selectJoinUrl(event))
                .people(selectOthers(event, ownAddress))
                .notes(Objects.requireNonNullElse(event.description(), ""))
                .invitation(buildInvitation(user, mailId))
                .build();
    }

    private Instant selectStart(StalwartCalendarEvent event) {
        // A whole day starts at the midnight of whoever looks at it
        if (event.isAllDay()) {
            return null;
        }
        return event.utcStart();
    }

    private Instant selectEnd(StalwartCalendarEvent event) {
        // It ends at their midnight too
        if (event.isAllDay()) {
            return null;
        }
        return event.utcEnd();
    }

    private LocalDate selectFirstDay(StalwartCalendarEvent event) {
        // The date is the same in every time zone
        if (event.isAllDay()) {
            return event.start().toLocalDate();
        }
        return null;
    }

    private LocalDate selectLastDay(StalwartCalendarEvent event) {
        // The last day is one of them
        if (event.isAllDay()) {
            return event.lastDay();
        }
        return null;
    }

    private MailboxEventInvitationResponse buildInvitation(Optional<Map.Entry<String, StalwartParticipant>> user,
                                                           String mailId) {
        // Nobody asked the user to come
        if (user.isEmpty()) {
            return null;
        }
        // Another mail program can hold more answers than Oba gives
        for (MailboxInvitationAnswer answer : MailboxInvitationAnswer.values()) {
            if (answer.getValue().equals(user.get().getValue().participationStatus())) {
                return MailboxEventInvitationResponse.builder()
                        .answer(answer)
                        .mailId(mailId)
                        .build();
            }
        }
        return MailboxEventInvitationResponse.builder()
                .answer(null)
                .mailId(mailId)
                .build();
    }

    private MailboxEventPlace selectPlace(StalwartCalendarEvent event) {
        // A link to join comes first: a meeting in a room can be joined from elsewhere too
        if (!event.virtualLocations().isEmpty()) {
            return MailboxEventPlace.CHAT;
        }
        // An address or a room
        if (!event.locations().isEmpty()) {
            return MailboxEventPlace.OFFICE;
        }
        return MailboxEventPlace.PRIVATE;
    }

    private String selectPlaceName(StalwartCalendarEvent event) {
        // Almost always one: a room or an address
        for (StalwartEventLocation location : event.locations().values()) {
            String name = MailHeaderTextUtil.clean(location.name(), MailboxConstant.PLACE_NAME_MAX_LENGTH);
            // One without a name says nothing to the user
            if (name != null && !name.isEmpty()) {
                return name;
            }
        }
        return null;
    }

    private String selectJoinUrl(StalwartCalendarEvent event) {
        // The first one the user can safely follow
        for (StalwartEventLocation meeting : event.virtualLocations().values()) {
            // Anybody can send an invitation, so its link is unchecked until here
            if (MailLinkUtil.isWebAddress(meeting.uri())) {
                return meeting.uri();
            }
        }
        return null;
    }

    private List<String> selectOthers(StalwartCalendarEvent event, String ownAddress) {
        List<String> people = new ArrayList<>();
        // Everybody the event names, its organizer included
        for (StalwartParticipant participant : event.participants().values()) {
            boolean isOther = !participant.address().equalsIgnoreCase(ownAddress);
            boolean isNamed = participant.name() != null && !participant.name().isBlank();
            // A name is easier to recognise than an address
            if (isOther && isNamed) {
                people.add(participant.name());
            } else if (isOther && !participant.address().isEmpty()) {
                people.add(participant.address());
            }
        }
        return people;
    }
}
