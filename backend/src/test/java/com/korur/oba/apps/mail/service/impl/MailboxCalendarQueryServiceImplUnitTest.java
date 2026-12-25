package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxEventQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxEventInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

import static com.korur.oba.apps.mail.mock_data.MailTestBench.event;
import static com.korur.oba.apps.mail.mock_data.MailTestBench.listed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Reading the user's calendar")
class MailboxCalendarQueryServiceImplUnitTest {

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

    /** From Monday to Monday in Istanbul, three hours before midnight in UTC. */
    private static MailboxEventQueryRequest week() {
        MailboxEventQueryRequest request = new MailboxEventQueryRequest();
        request.setFrom(Instant.parse("2026-12-27T21:00:00Z"));
        request.setTo(Instant.parse("2027-01-03T21:00:00Z"));
        request.setTimeZone(ZoneId.of("Europe/Istanbul"));
        return request;
    }

    private static String timed(String start, String end) {
        return event("e1", "2026-12-28", "accepted", "").replace("2026-12-28T08:00:00Z", start)
                .replace("2026-12-28T09:00:00Z", end);
    }

    @Nested
    @DisplayName("The events of a period")
    class ListEvents {

        @Test
        @DisplayName("Asks for the period and a day on both sides, in the user's own account")
        void week_isAskedWithADayToSpare() {
            // Arrange: an empty week.
            bench.stalwart.answerMethod("CalendarEvent/get", listed());

            // Act: read it.
            assertThat(bench.calendarService.listEvents(week())).isEmpty();

            // Assert: one day before and one after.
            JsonNode query = bench.stalwart.callsOf("CalendarEvent/query").getFirst();
            assertThat(query.path("accountId").asString()).isEqualTo(MailTestBench.AYLA_ACCOUNT);
            assertThat(query.path("filter").path("after").asString()).isEqualTo("2026-12-26T21:00:00");
            assertThat(query.path("filter").path("before").asString()).isEqualTo("2027-01-04T21:00:00");
        }

        @Test
        @DisplayName("Events come in the order of their start")
        void events_areInOrder() {
            // Arrange: the later one first.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e2", "2026-12-29", "accepted", ""),
                    event("e1", "2026-12-28", "needs-action", "")));

            // Act and Assert: also one that the user has not answered yet.
            assertThat(bench.calendarService.listEvents(week())).extracting(MailboxEventResponse::id)
                    .containsExactly("e1", "e2");
        }

        @ParameterizedTest(name = "{0} to {1}")
        @CsvSource({
                "2026-12-27T20:00:00Z,2026-12-27T21:00:00Z,false", "2026-12-27T20:00:00Z,2026-12-27T21:01:00Z,true",
                "2026-12-27T21:00:00Z,2026-12-27T21:00:00Z,true", "2027-01-03T20:59:00Z,2027-01-03T22:00:00Z,true",
                "2027-01-03T21:00:00Z,2027-01-03T22:00:00Z,false", "2026-12-20T08:00:00Z,2027-01-10T08:00:00Z,true"})
        @DisplayName("Only an event with a part in the period is listed, although a day more is asked for")
        void eventAroundThePeriod_isLeftOut(String start, String end, boolean isListed) {
            // Arrange: an event near the start or the end.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(timed(start, end)));

            // Act and Assert: the end of the period is no part of it.
            assertThat(bench.calendarService.listEvents(week())).hasSize(countOf(isListed));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"2026-12-27,false", "2026-12-28,true", "2027-01-03,true", "2027-01-04,false"})
        @DisplayName("An event of a whole day is listed when that day of the viewer is in the period")
        void wholeDay_isTheViewersDay(String day, boolean isListed) {
            // Arrange: a day the server counts from midnight in UTC.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", day, "accepted",
                    ",\"showWithoutTime\":true").replace("PT1H", "P1D")));

            // Act and Assert: Monday to Sunday.
            assertThat(bench.calendarService.listEvents(week())).hasSize(countOf(isListed));
        }

        private int countOf(boolean isListed) {
            if (isListed) {
                return 1;
            }
            return 0;
        }

        @Test
        @DisplayName("A period no calendar shows is refused before the mail server is asked")
        void longPeriod_isRefused() {
            // Arrange: a year.
            MailboxEventQueryRequest request = week();
            request.setTo(Instant.parse("2027-12-28T00:00:00Z"));

            // Act and Assert: nothing is read.
            assertThatThrownBy(() -> bench.calendarService.listEvents(request))
                    .isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @ParameterizedTest(name = "answer={0}{1}")
        @CsvSource({"declined,''", "accepted,',\"status\":\"cancelled\"'"})
        @DisplayName("An event the user declined or the organizer called off is left out")
        void eventWithoutTheUser_isLeftOut(String answer, String more) {
            // Arrange: it is still in the calendar.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", answer, more)));

            // Act and Assert: not shown.
            assertThat(bench.calendarService.listEvents(week())).isEmpty();
        }

        @Test
        @DisplayName("An invitation names the mail it is answered in")
        void invitation_namesItsMail() {
            // Arrange: an event, and the mail that brought it.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "accepted", "")));
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", listed("{\"id\":\"m1\",\"attachments\":[{\"blobId\":\"b1\","
                    + "\"type\":\"text/calendar\",\"size\":9}]}"));
            bench.stalwart.answerMethod("CalendarEvent/parse",
                    "{\"parsed\":{\"b1\":{\"uid\":\"uid-e1\",\"method\":\"request\"}}}");

            // Act and Assert: with the mailbox it is in.
            assertThat(bench.calendarService.listEvents(week()).getFirst().invitation().mailId()).isEqualTo("own.m1");
        }

        @Test
        @DisplayName("The week is shown when the mails cannot be searched")
        void failedSearch_keepsTheWeek() {
            // Arrange: an invitation, and a server that finds no mail.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "accepted", "")));
            bench.stalwart.refuseMethod("Email/query", "serverFail");

            // Act: read the week.
            MailboxEventResponse event = bench.calendarService.listEvents(week()).getFirst();

            // Assert: without the mail.
            assertThat(event.invitation())
                    .isEqualTo(new MailboxEventInvitationResponse(MailboxInvitationAnswer.ACCEPTED, null));
        }

        @Test
        @DisplayName("For an event of the user's own no mail is looked for")
        void ownEvent_searchesNoMail() {
            // Arrange: nobody invited Ayla.
            bench.stalwart.answerMethod("CalendarEvent/get", listed("""
                    {"id":"e1","uid":"uid-e1","title":"Dentist","utcStart":"2026-12-28T08:00:00Z",
                     "utcEnd":"2026-12-28T09:00:00Z","start":"2026-12-28T09:00:00","duration":"PT1H"}"""));

            // Act: read the week.
            bench.calendarService.listEvents(week());

            // Assert: one request less.
            assertThat(bench.stalwart.callsOf("Email/query")).isEmpty();
        }
    }
}
