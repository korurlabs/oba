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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.dto.response.MailboxInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

import static com.korur.oba.apps.mail.mock_data.MailTestBench.event;
import static com.korur.oba.apps.mail.mock_data.MailTestBench.listed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Invitations by mail")
class MailboxInvitationUnitTest {

    private static final String DAY = "2026-12-28";
    private static final String SAVED = "{\"updated\":{\"e1\":null},\"created\":{\"event\":{\"id\":\"e1\"}}}";

    private MailTestBench bench;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
        bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m1\":null}}");
        bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event("e1", DAY, "needs-action", "")));
        bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
        bench.stalwart.answerMethod("CalendarEvent/set", SAVED);
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private static String parsed(String event) {
        return "{\"parsed\":{\"b-ics\":" + event + "}}";
    }

    // Half an hour of another meeting.
    private static String eventAt(String start) {
        return event("e2", DAY, "accepted", "")
                .replaceAll("\"utcStart\":\"[^\"]*\"", "\"utcStart\":\"" + start + "\"")
                .replaceAll("\"utcEnd\":\"[^\"]*\"", "\"utcEnd\":\"" + Instant.parse(start).plusSeconds(1800) + "\"");
    }

    private String givenAnswer(int index) {
        return bench.stalwart.callsOf("CalendarEvent/set").get(index).path("update").path("e1")
                .path("participants/p~12/participationStatus").asString("");
    }

    @Nested
    @DisplayName("Shown with the mail")
    class Shown {

        @Test
        @DisplayName("The event itself, a declined one and one marked as free do not make the user busy")
        void onlyTheInvitationThen_isFree() {
            // Arrange: three events at that time, none of which takes the user's time.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "needs-action", ""),
                    event("e2", DAY, "declined", ""), event("e3", DAY, "accepted", ",\"freeBusyStatus\":\"free\"")));

            // Act: open the mail.
            MailboxMessageResponse mail = bench.queryService.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: when it is, and that the user can come.
            assertThat(mail.invitation().startsAt()).hasToString("2026-12-28T08:00:00Z");
            assertThat(mail.invitation().isFree()).isTrue();
        }

        @Test
        @DisplayName("Another event at that time makes the user busy")
        void otherEventThen_isNotFree() {
            // Arrange: another meeting the user goes to.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e2", DAY, "accepted", "")));

            // Act and Assert: not free.
            assertThat(bench.queryService.getMail("own.m1", false, ZoneOffset.UTC).invitation().isFree()).isFalse();
        }

        @Test
        @DisplayName("A whole day is the day of the user, for the invitation and for what they have already")
        void allDayInvitation_countsTheUsersDay() {
            // Arrange: the 28th, with something at 00:30 of that day in Istanbul, at 00:30 of the day after, and
            // for the whole day.
            ZoneId istanbul = ZoneId.of("Europe/Istanbul");
            String wholeDay = ",\"showWithoutTime\":true";
            bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event("e1", DAY, "needs-action", wholeDay)
                    .replace("PT1H", "P1D")));
            bench.stalwart.answerMethod("CalendarEvent/get", listed(eventAt("2026-12-27T21:30:00Z")),
                    listed(eventAt("2026-12-28T21:30:00Z")),
                    listed(event("e2", DAY, "accepted", wholeDay).replace("PT1H", "P1D")));

            // Act and Assert: busy, free, and busy.
            assertThat(bench.queryService.getMail("own.m1", false, istanbul).invitation().isFree()).isFalse();
            assertThat(bench.queryService.getMail("own.m1", false, istanbul).invitation().isFree()).isTrue();
            assertThat(bench.queryService.getMail("own.m1", false, istanbul).invitation().isFree()).isFalse();
        }

        @Test
        @DisplayName("An invitation without the id that every calendar knows it by cannot be answered")
        void withoutUid_isLeftOut() {
            // Arrange: a file that breaks the standard.
            bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event("e1", DAY, "needs-action", "")
                    .replace("\"uid\":\"uid-e1\",", "")));

            // Act and Assert: the mail is shown, and there is nothing to answer.
            assertThat(bench.queryService.getMail("own.m1", false, ZoneOffset.UTC).invitation()).isNull();
            assertThatThrownBy(() -> bench.changeService.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("One of whole days has dates and no time")
        void allDayInvitation_hasDates() {
            // Arrange: two whole days.
            bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event("e1", DAY, "needs-action",
                    ",\"showWithoutTime\":true").replace("PT1H", "P2D")));
            bench.stalwart.answerMethod("CalendarEvent/get", "{\"list\":[]}");

            // Act: open the mail.
            MailboxInvitationResponse invitation = bench.queryService.getMail("own.m1", false, ZoneOffset.UTC).invitation();

            // Assert: the first and the last day.
            assertThat(invitation).isEqualTo(MailboxInvitationResponse.builder().isAllDay(true).isFree(true)
                    .startDate(LocalDate.parse(DAY)).endDate(LocalDate.parse("2026-12-29")).build());
        }

        @Test
        @DisplayName("One that was called off, or that invites somebody else, an answer to the user's own meeting "
                + "and the user's own invitation are not offered")
        void notForTheUser_isLeftOut() {
            // Act and Assert: the mail is shown without a question.
            for (String event : List.of(event("e1", DAY, "needs-action", ",\"status\":\"cancelled\""),
                    event("e1", DAY, "needs-action", "").replace("Ayla@example.test", "can@example.test"),
                    event("e1", DAY, "accepted", "").replace("\"request\"", "\"reply\""),
                    event("e1", DAY, "accepted", "").replace("berk@", "ayla@").replace("Ayla@", "can@"))) {
                bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event));
                assertThat(bench.queryService.getMail("own.m1", false, ZoneOffset.UTC).invitation()).isNull();
            }
        }

        @Test
        @DisplayName("When the invitation cannot be read, the mail can still be read")
        void unreadableInvitation_mailIsShown() {
            // Arrange and Act and Assert: a date nobody can read, and a file the server cannot parse or find.
            for (String answer : List.of(parsed(event("e1", DAY, "accepted", "").replace(DAY, "someday")),
                    "{\"notParsable\":[\"b-ics\"]}", "{\"notFound\":[\"b-ics\"]}")) {
                bench.stalwart.answerMethod("CalendarEvent/parse", answer);
                assertThat(bench.queryService.getMail("own.m1", false, ZoneOffset.UTC).invitation()).isNull();
            }

            // Arrange, Act and Assert: a server that refuses to parse at all.
            bench.stalwart.refuseMethod("CalendarEvent/parse", "invalidArguments");
            assertThat(bench.queryService.getMail("own.m1", false, ZoneOffset.UTC).invitation()).isNull();
        }
    }

    @Nested
    @DisplayName("Answered")
    class Answered {

        @Test
        @DisplayName("The calendar and the mail know the answer, and the undo takes it back in both")
        void answer_canBeUndone() {
            // Arrange: the event is in the calendar.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "needs-action", "")));

            // Act: accept it, then undo that.
            String undoToken = bench.changeService.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED)
                    .undoToken();
            bench.changeService.undoChange(undoToken);

            // Assert: both changes in the calendar, and the mark on the mail.
            assertThat(givenAnswer(0)).isEqualTo("accepted");
            assertThat(givenAnswer(1)).isEqualTo("needs-action");
            JsonNode marked = bench.stalwart.callsOf("Email/set").getFirst().path("update").path("m1");
            assertThat(marked.path("keywords/oba-accepted").asBoolean()).isTrue();
        }

        @Test
        @DisplayName("An undo that was changed on the way touches nobody's answer")
        void changedUndo_isRefused() {
            // Arrange: an unknown answer, and an event without the user in it.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "accepted", "")
                    .replace("Ayla@", "can@")));

            // Act and Assert: both refused, and nothing changed.
            for (EventAnswer answer : List.of(new EventAnswer("uid-e1", "delegated"),
                    new EventAnswer("uid-e1", "declined"))) {
                String token = bench.undoTokenHelper.write(new MailUndo(null, answer, List.of()));
                assertThatThrownBy(() -> bench.changeService.undoChange(token)).isInstanceOf(NotFoundException.class);
            }
            assertThat(bench.stalwart.callsOf("CalendarEvent/set")).isEmpty();
        }

        @Test
        @DisplayName("An event the calendar does not have is put in it first")
        void missingEvent_isAdded() {
            // Arrange: not in the calendar, then in it.
            bench.stalwart.answerMethod("Calendar/get", "{\"list\":[{\"id\":\"c1\",\"isDefault\":true}]}");
            bench.stalwart.answerMethod("CalendarEvent/get", "{\"list\":[]}",
                    listed(event("e1", DAY, "needs-action", "")));

            // Act: decline it.
            bench.changeService.answerInvitation("own.m1", MailboxInvitationAnswer.DECLINED);

            // Assert: added, then answered.
            assertThat(bench.stalwart.callsOf("CalendarEvent/set").getFirst().path("create").path("event")
                    .path("calendarIds").path("c1").asBoolean()).isTrue();
            assertThat(givenAnswer(1)).isEqualTo("declined");
        }

        @Test
        @DisplayName("A mail without an invitation, and one of a shared mailbox, cannot be answered")
        void noInvitation_isNotFound() {
            // Act and Assert: in the shared mailbox, and without a calendar file.
            assertThatThrownBy(() -> bench.changeService.answerInvitation("info.m1",
                    MailboxInvitationAnswer.ACCEPTED)).isInstanceOf(NotFoundException.class);
            bench.stalwart.answerMethod("Email/get",
                    "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true}}]}");
            assertThatThrownBy(() -> bench.changeService.answerInvitation("own.m1",
                    MailboxInvitationAnswer.ACCEPTED)).isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("CalendarEvent/set")).isEmpty();
        }
    }
}
