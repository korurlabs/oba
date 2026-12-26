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
                            MailboxEventPlace.PRIVATE, "", null, List.of("Berk"), "Room 4",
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
            assertThat(mapper.toResponse(event("accepted", more), AYLA, null).place()).isEqualTo(place);
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource(delimiter = '|', textBlock = """
                {"l":{"name":" Room 4\\nMain street 1 "}}            | Room 4 Main street 1
                {"l":{},"m":{"name":" "},"n":{"name":"Room 5"}}     | Room 5
                {"l":{}}                                            | ''
                """)
        @DisplayName("A room or an address has its name on one line")
        void location_isNamed(String locations, String name) {
            // Act and Assert: the first one with a name.
            assertThat(mapper.toResponse(event("accepted", ",\"locations\":" + locations), AYLA, null).placeName())
                    .isEqualTo(name);
        }

        @Test
        @DisplayName("An online meeting has the first link that can be followed, and keeps its room")
        void onlineMeeting_hasItsLink() {
            // Arrange: a room, a telephone number and two web addresses.
            String more = ",\"locations\":{\"l\":{\"name\":\"Room 4\"}},\"virtualLocations\":{"
                    + "\"a\":{\"uri\":\"tel:+31201234567\"},\"b\":{\"uri\":\"https://meet.example/x?pwd=1\"},"
                    + "\"c\":{\"uri\":\"https://meet.example/y\"}}";

            // Act: map it.
            MailboxEventResponse response = mapper.toResponse(event("accepted", more), AYLA, null);

            // Assert: both ways to take part.
            assertThat(response.place()).isEqualTo(MailboxEventPlace.CHAT);
            assertThat(response.placeName()).isEqualTo("Room 4");
            assertThat(response.joinUrl()).isEqualTo("https://meet.example/x?pwd=1");
        }

        @Test
        @DisplayName("A link that could do harm is left out")
        void unsafeLink_isLeftOut() {
            // Act: map a meeting with a script for a link.
            MailboxEventResponse response = mapper.toResponse(event("accepted",
                    ",\"virtualLocations\":{\"v\":{\"uri\":\"javascript:alert(1)\"}}"), AYLA, null);

            // Assert: online, with nothing to click on.
            assertThat(response.place()).isEqualTo(MailboxEventPlace.CHAT);
            assertThat(response.joinUrl()).isNull();
        }

        @Test
        @DisplayName("Somebody without a name is shown by address")
        void unnamedPerson_isShownByAddress() {
            // Act and Assert: seen by Berk, Ayla has no name.
            assertThat(mapper.toResponse(event("accepted", ""), "berk@example.test", null).people()).hasSize(1)
                    .first().asString().isEqualToIgnoringCase(AYLA);
        }
    }
}
