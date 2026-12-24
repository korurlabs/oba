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
import java.util.List;

// 4. Internal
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
            MailboxMessageResponse mail = bench.queryService.getMail("own.m1", false);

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
            assertThat(bench.queryService.getMail("own.m1", false).invitation().isFree()).isFalse();
        }

        @Test
        @DisplayName("One that was called off, or that invites somebody else, is not offered")
        void notForTheUser_isLeftOut() {
            // Act and Assert: the mail is shown without a question.
            for (String event : List.of(event("e1", DAY, "needs-action", ",\"status\":\"cancelled\""),
                    event("e1", DAY, "needs-action", "").replace("Ayla@example.test", "can@example.test"))) {
                bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event));
                assertThat(bench.queryService.getMail("own.m1", false).invitation()).isNull();
            }
        }

        @Test
        @DisplayName("When the invitation cannot be read, the mail can still be read")
        void unreadableInvitation_mailIsShown() {
            // Arrange: an invitation with a date nobody can read.
            bench.stalwart.answerMethod("CalendarEvent/parse",
                    parsed(event("e1", DAY, "accepted", "").replace(DAY, "someday")));

            // Act and Assert: the mail without its invitation.
            assertThat(bench.queryService.getMail("own.m1", false).invitation()).isNull();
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
