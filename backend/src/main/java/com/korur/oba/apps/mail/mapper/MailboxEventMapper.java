package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxEventInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.enums.MailboxEventPlace;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.util.MailEventUtil;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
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
        // Dates or instants, never both
        return buildEvent(event, MailEventUtil.findParticipant(event, ownAddress), ownAddress, mailId);
    }

    /**
     * Maps the invitation of the user to an event.
     *
     * @param user what the event says about the user, or empty when they were not invited
     * @param mailId the mail that invited them, or null when it was not found
     * @return the invitation, or null for an event of their own
     */
    public MailboxEventInvitationResponse toInvitationResponse(
            Optional<Map.Entry<String, StalwartParticipant>> user, String mailId) {
        // Only for somebody who was invited
        return buildInvitation(user, mailId);
    }

    /**
     * Maps where an event takes place.
     *
     * @param event the event
     * @return online first, because a meeting in a room can be joined from elsewhere too
     */
    public MailboxEventPlace toPlace(StalwartCalendarEvent event) {
        // The server names links and rooms apart
        return selectPlace(event);
    }

    /**
     * Maps the others who take part.
     *
     * @param event      the event
     * @param ownAddress the user's own address
     * @return their names, or their addresses where there is no name
     */
    public List<String> toPeople(StalwartCalendarEvent event, String ownAddress) {
        // Without the user, who knows that they are in it
        return selectOthers(event, ownAddress);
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
        // A link to join
        if (!event.virtualLocations().isEmpty()) {
            return MailboxEventPlace.CHAT;
        }
        // An address or a room
        if (!event.locations().isEmpty()) {
            return MailboxEventPlace.OFFICE;
        }
        return MailboxEventPlace.PRIVATE;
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

    private MailboxEventResponse buildEvent(StalwartCalendarEvent event,
                                            Optional<Map.Entry<String, StalwartParticipant>> user, String ownAddress,
                                            String mailId) {
        MailboxEventResponse.MailboxEventResponseBuilder response = MailboxEventResponse.builder()
                .id(event.id())
                .title(Objects.requireNonNullElse(event.title(), ""))
                .isAllDay(event.isAllDay())
                .place(toPlace(event))
                .people(toPeople(event, ownAddress))
                .notes(Objects.requireNonNullElse(event.description(), ""))
                .invitation(toInvitationResponse(user, mailId));
        // Whole days have dates, which are the same in every time zone
        if (event.isAllDay()) {
            return response.startDate(event.start().toLocalDate()).endDate(event.lastDay()).build();
        }
        return response.startsAt(event.utcStart()).endsAt(event.utcEnd()).build();
    }
}
