package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.enums.MailboxEventPlace;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.mock_data.MailTestBench;

import static com.korur.oba.apps.mail.mock_data.MailTestBench.event;
import static com.korur.oba.apps.mail.mock_data.MailTestBench.listed;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Reading the user's calendar")
class MailboxCalendarQueryServiceImplUnitTest {

    private static final LocalDate WEEK = LocalDate.of(2026, 12, 28);

    private MailTestBench bench;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("The events of a week")
    class ListEvents {

        @Test
        @DisplayName("Asks for the week and a day on both sides, in the user's own account")
        void week_isAskedWithADayToSpare() {
            // Arrange: an empty week.
            bench.stalwart.answerMethod("CalendarEvent/get", listed());

            // Act: read it.
            assertThat(bench.calendarService.listEvents(WEEK)).isEmpty();

            // Assert: from Sunday to the end of the next Monday.
            JsonNode query = bench.stalwart.callsOf("CalendarEvent/query").getFirst();
            assertThat(query.path("accountId").asString()).isEqualTo(MailTestBench.AYLA_ACCOUNT);
            assertThat(query.path("filter").path("after").asString()).isEqualTo("2026-12-27T00:00:00");
            assertThat(query.path("filter").path("before").asString()).isEqualTo("2027-01-05T00:00:00");
        }

        @Test
        @DisplayName("An event shows the others, the place and the answer the user gave")
        void event_isShownAsTheUserSeesIt() {
            // Arrange: a meeting online, and one the user has not answered, in a room.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(
                    event("e1", "2026-12-28", "accepted", ",\"virtualLocations\":{\"v\":{}}"),
                    event("e2", "2026-12-29", "needs-action", ",\"locations\":{\"l\":{}}")));

            // Act: read the week.
            List<MailboxEventResponse> events = bench.calendarService.listEvents(WEEK);

            // Assert: without the user among the people.
            assertThat(events).extracting(MailboxEventResponse::place)
                    .containsExactly(MailboxEventPlace.CHAT, MailboxEventPlace.OFFICE);
            assertThat(events.getFirst().people()).containsExactly("Berk");
            assertThat(events.getFirst().invitation().answer()).isEqualTo(MailboxInvitationAnswer.ACCEPTED);
            assertThat(events.getLast().invitation().answer()).isNull();
        }

        @Test
        @DisplayName("An invitation names the newest mail that holds it")
        void invitation_namesItsMail() {
            // Arrange: an event, a mail that only has the same title, and two with its invitation.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "accepted", "")));
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m4\",\"m3\",\"m2\",\"m1\"]}");
            String file = "{\"id\":\"%s\",\"attachments\":[{\"blobId\":\"%s\",\"type\":\"text/calendar\",\"size\":9}]}";
            bench.stalwart.answerMethod("Email/get", listed("{\"id\":\"m4\"}", file.formatted("m3", "b3"),
                    file.formatted("m2", "b2"), file.formatted("m1", "b1")));
            bench.stalwart.answerMethod("CalendarEvent/parse", """
                    {"parsed":{"b3":{"uid":"uid-e1","method":"reply"},"b2":[{"uid":"uid-e1","method":"REQUEST"}],
                     "b1":{"uid":"uid-e1","method":"request"}}}""");

            // Act and Assert: not the answer of somebody else.
            assertThat(bench.calendarService.listEvents(WEEK).getFirst().invitation().mailId()).isEqualTo("own.m2");
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("{\"subject\":\"Planning\"}");
        }

        @Test
        @DisplayName("The week is shown when the mails cannot be searched")
        void failedSearch_keepsTheWeek() {
            // Arrange: an invitation, and a server that finds no mail.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "accepted", "")));
            bench.stalwart.refuseMethod("Email/query", "serverFail");

            // Act: read the week.
            MailboxEventResponse event = bench.calendarService.listEvents(WEEK).getFirst();

            // Assert: without the mail.
            assertThat(event.invitation().answer()).isEqualTo(MailboxInvitationAnswer.ACCEPTED);
            assertThat(event.invitation().mailId()).isNull();
        }

        @Test
        @DisplayName("An event of whole days has its first and last date, and no time")
        void allDayEvent_hasDates() {
            // Arrange: three days off.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "accepted",
                    ",\"showWithoutTime\":true").replace("PT1H", "P3D")));

            // Act: read the week.
            MailboxEventResponse event = bench.calendarService.listEvents(WEEK).getFirst();

            // Assert: the last day is one of them.
            assertThat(event.isAllDay()).isTrue();
            assertThat(event.startDate()).isEqualTo(WEEK);
            assertThat(event.endDate()).isEqualTo("2026-12-30");
            assertThat(event.startsAt()).isNull();
            assertThat(event.endsAt()).isNull();
        }

        @Test
        @DisplayName("Declined and called off events are left out")
        void eventsWithoutTheUser_areLeftOut() {
            // Arrange: one of each.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "declined", ""),
                    event("e2", "2026-12-28", "accepted", ",\"status\":\"cancelled\"")));

            // Act and Assert: neither is shown.
            assertThat(bench.calendarService.listEvents(WEEK)).isEmpty();
        }

        @Test
        @DisplayName("An event of the user's own has no invitation")
        void ownEvent_hasNoInvitation() {
            // Arrange: no participants at all.
            bench.stalwart.answerMethod("CalendarEvent/get", """
                    {"list":[{"id":"e1","uid":"u","utcStart":"2026-12-28T08:00:00Z",
                      "utcEnd":"2026-12-28T09:00:00Z"}]}""");

            // Act: read the week.
            MailboxEventResponse event = bench.calendarService.listEvents(WEEK).getFirst();

            // Assert: time kept free, and empty instead of missing texts.
            assertThat(event.invitation()).isNull();
            assertThat(event.place()).isEqualTo(MailboxEventPlace.PRIVATE);
            assertThat(event.title()).isEmpty();
        }
    }
}
