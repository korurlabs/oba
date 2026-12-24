package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.response.MailboxEventInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.enums.MailboxEventPlace;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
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
     * @param mailId     the mail that invited the user, or null when it was not found
     * @return the event as the user sees it
     */
    public MailboxEventResponse toResponse(StalwartCalendarEvent event, String ownAddress, String mailId) {
        MailboxEventResponse.MailboxEventResponseBuilder response = MailboxEventResponse.builder()
                .id(event.id())
                .title(Objects.requireNonNullElse(event.title(), ""))
                .isAllDay(event.isAllDay())
                .place(selectPlace(event))
                .people(selectPeople(event, ownAddress))
                .notes(Objects.requireNonNullElse(event.description(), ""))
                .invitation(selectInvitation(event, ownAddress, mailId));
        // Whole days have dates, which are the same in every time zone
        if (event.isAllDay()) {
            return response.startDate(event.start().toLocalDate()).endDate(event.lastDay()).build();
        }
        return response.startsAt(event.utcStart()).endsAt(event.utcEnd()).build();
    }

    private MailboxEventPlace selectPlace(StalwartCalendarEvent event) {
        if (!event.virtualLocations().isEmpty()) {
            return MailboxEventPlace.CHAT;
        }
        if (!event.locations().isEmpty()) {
            return MailboxEventPlace.OFFICE;
        }
        return MailboxEventPlace.PRIVATE;
    }

    private List<String> selectPeople(StalwartCalendarEvent event, String ownAddress) {
        List<String> people = new ArrayList<>();
        for (StalwartParticipant participant : event.participants().values()) {
            String address = participant.address();
            boolean isNamed = participant.name() != null && !participant.name().isBlank();
            if (!address.equalsIgnoreCase(ownAddress) && isNamed) {
                people.add(participant.name());
            } else if (!address.equalsIgnoreCase(ownAddress) && !address.isEmpty()) {
                people.add(address);
            }
        }
        return people;
    }

    private MailboxEventInvitationResponse selectInvitation(StalwartCalendarEvent event, String ownAddress,
                                                            String mailId) {
        for (Map.Entry<String, StalwartParticipant> participant : event.participants().entrySet()) {
            boolean isUser = participant.getValue().address().equalsIgnoreCase(ownAddress);
            // Who organizes an event was not invited to it
            if (isUser && !participant.getValue().roles().containsKey(MailboxConstant.EVENT_ORGANIZER)) {
                return new MailboxEventInvitationResponse(
                        selectAnswer(participant.getValue().participationStatus()), mailId);
            }
        }
        return null;
    }

    private MailboxInvitationAnswer selectAnswer(String status) {
        for (MailboxInvitationAnswer answer : MailboxInvitationAnswer.values()) {
            if (answer.getValue().equals(status)) {
                return answer;
            }
        }
        return null;
    }
}
