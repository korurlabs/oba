package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxEventInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.enums.MailboxEventPlace;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Mapping the events of the calendar")
class MailboxEventMapperUnitTest {

    private static final String AYLA = "ayla@example.test";

    private final MailboxEventMapper mapper = new MailboxEventMapper();

    private static StalwartCalendarEvent event(String answer, String more) {
        return read(MailTestBench.event("e1", "2026-12-28", answer, more));
    }

    private static StalwartCalendarEvent read(String json) {
        return JsonMapper.builder().build().readValue(json, StalwartCalendarEvent.class);
    }

    @Nested
    @DisplayName("An event")
    class ToResponse {

        @Test
        @DisplayName("Every field of an event with a time")
        void timedEvent_mapsEveryField() {
            // Act and Assert: the user is not among the people, and there are no dates.
            assertThat(mapper.toResponse(event("accepted", ",\"description\":\"Room 4\""), AYLA, "own.m1"))
                    .isEqualTo(new MailboxEventResponse("e1", "Planning", false,
                            Instant.parse("2026-12-28T08:00:00Z"), Instant.parse("2026-12-28T09:00:00Z"), null, null,
                            MailboxEventPlace.PRIVATE, List.of("Berk"), "Room 4",
                            new MailboxEventInvitationResponse(MailboxInvitationAnswer.ACCEPTED, "own.m1")));
        }

        @Test
        @DisplayName("An event of whole days has its first and last date, and no time")
        void allDayEvent_hasDates() {
            // Arrange: three days off.
            StalwartCalendarEvent event = read(MailTestBench.event("e1", "2026-12-28", "accepted",
                    ",\"showWithoutTime\":true").replace("PT1H", "P3D"));

            // Act: map it.
            MailboxEventResponse response = mapper.toResponse(event, AYLA, null);

            // Assert: the last day is one of them.
            assertThat(response.isAllDay()).isTrue();
            assertThat(response.startDate()).isEqualTo(LocalDate.of(2026, 12, 28));
            assertThat(response.endDate()).isEqualTo(LocalDate.of(2026, 12, 30));
            assertThat(response.startsAt()).isNull();
            assertThat(response.endsAt()).isNull();
        }

        @Test
        @DisplayName("An event without words has empty ones")
        void missingTexts_areEmpty() {
            // Act: map an event with nothing but a time.
            MailboxEventResponse response = mapper.toResponse(read("""
                    {"id":"e1","utcStart":"2026-12-28T08:00:00Z","utcEnd":"2026-12-28T09:00:00Z"}"""), AYLA, null);

            // Assert: the web app need not look for null.
            assertThat(response.title()).isEmpty();
            assertThat(response.notes()).isEmpty();
            assertThat(response.people()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Its invitation")
    class ToInvitationResponse {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"accepted,ACCEPTED", "declined,DECLINED", "needs-action,", "tentative,"})
        @DisplayName("It has the answer the user gave, if Oba knows it")
        void invitedUser_hasTheAnswer(String status, MailboxInvitationAnswer answer) {
            // Act and Assert: without one of the two the user can still answer.
            assertThat(mapper.toResponse(event(status, ""), AYLA, null).invitation())
                    .isEqualTo(new MailboxEventInvitationResponse(answer, null));
        }

        @Test
        @DisplayName("The organizer was not invited")
        void organizer_hasNoInvitation() {
            // Act and Assert: Berk made this event.
            assertThat(mapper.toResponse(event("accepted", ""), "berk@example.test", null).invitation()).isNull();
        }
    }

    @Nested
    @DisplayName("Its place")
    class ToPlace {

        @ParameterizedTest(name = "{1}")
        @CsvSource(delimiter = '|', textBlock = """
                ,"virtualLocations":{"v":{}}                       | CHAT
                ,"locations":{"l":{}}                              | OFFICE
                ,"locations":{"l":{}},"virtualLocations":{"v":{}}  | CHAT
                ''                                                 | PRIVATE
                """)
        @DisplayName("A link to join comes before a room")
        void place_isNamed(String more, MailboxEventPlace place) {
            // Act and Assert: one of three.
            assertThat(mapper.toPlace(event("accepted", more))).isEqualTo(place);
        }
    }

    @Nested
    @DisplayName("The others who take part")
    class ToPeople {

        @Test
        @DisplayName("Somebody without a name is shown by address")
        void unnamedPerson_isShownByAddress() {
            // Act and Assert: seen by Berk, Ayla has no name.
            assertThat(mapper.toPeople(event("accepted", ""), "berk@example.test")).hasSize(1)
                    .first().asString().isEqualToIgnoringCase(AYLA);
        }
    }
}
