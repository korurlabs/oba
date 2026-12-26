package com.korur.oba.apps.mail.helper;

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
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

import static com.korur.oba.apps.mail.mock_data.MailTestBench.event;
import static com.korur.oba.apps.mail.mock_data.MailTestBench.listed;
import static com.korur.oba.apps.mail.mock_data.MailTestBench.parsed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The invitation in a mail")
class MailInvitationHelperUnitTest {

    private static final String DAY = "2026-12-28";

    private MailTestBench bench;
    private MailInvitationHelper helper;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        helper = bench.invitationHelper;
        bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
        bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event("e1", DAY, "needs-action", "")));
        bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
        bench.stalwart.answerMethod("CalendarEvent/get", "{\"list\":[]}");
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Finding it")
    class Find {

        private Optional<MailInvitation> find(String mailId) {
            OpenMailboxes mailboxes = bench.accessHelper.open();
            return helper.find(mailboxes, bench.mailLocator.find(mailboxes, mailId));
        }

        @Test
        @DisplayName("It is read from the calendar file of the mail")
        void invitation_isRead() {
            // Act: look for it.
            MailInvitation invitation = find("own.m1").orElseThrow();

            // Assert: the file and its event.
            assertThat(invitation.blobId()).isEqualTo("b-ics");
            assertThat(invitation.event().uid()).isEqualTo("uid-e1");
        }

        @Test
        @DisplayName("One to somebody else is none")
        void foreignInvitation_isNone() {
            // Arrange: a forwarded mail.
            bench.stalwart.answerMethod("CalendarEvent/parse", parsed(event("e1", DAY, "needs-action", "")
                    .replace("Ayla@example.test", "can@example.test")));

            // Act and Assert: nothing the user can answer.
            assertThat(find("own.m1")).isEmpty();
        }

        @Test
        @DisplayName("A mail of a shared mailbox has none, because nobody can answer for everybody")
        void sharedMail_hasNone() {
            // Act and Assert: the file is not even read.
            assertThat(find("info.m1")).isEmpty();
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse")).isEmpty();
        }

        @ParameterizedTest(name = "{0} of {1} bytes")
        @CsvSource({"application/pdf,900", "text/calendar,900000000"})
        @DisplayName("A file of another kind, and one too large to read, is left alone")
        void otherFile_isLeftAlone(String type, long size) {
            // Arrange: a mail with that file.
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL.replace("text/calendar", type)
                    .replace("900", String.valueOf(size)));

            // Act and Assert: the file is not read.
            assertThat(find("own.m1")).isEmpty();
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse")).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"notParsable", "notFound"})
        @DisplayName("A file the server cannot read or find holds none")
        void unreadableFile_holdsNone(String reason) {
            // Arrange: the server says why.
            bench.stalwart.answerMethod("CalendarEvent/parse", "{\"" + reason + "\":[\"b-ics\"]}");

            // Act and Assert: nothing to answer.
            assertThat(find("own.m1")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Whether the user is free then")
    class IsFree {

        private static final String WHOLE_DAY = ",\"showWithoutTime\":true";

        /** Half an hour of another meeting. */
        private static String meetingAt(String start, String end) {
            return event("e2", DAY, "accepted", "").replace(DAY + "T08:00:00Z", start).replace(DAY + "T09:00:00Z", end);
        }

        private static String wholeDay(String id) {
            return event(id, DAY, "accepted", WHOLE_DAY).replace("PT1H", "P1D");
        }

        private boolean isFree(String invitation, String zone) {
            return helper.isFree(bench.accessHelper.open(),
                    JsonMapper.builder().build().readValue(invitation, StalwartCalendarEvent.class), ZoneId.of(zone));
        }

        @Test
        @DisplayName("Another event at that time makes the user busy")
        void otherEvent_isBusy() {
            // Arrange: another meeting the user goes to.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e2", DAY, "accepted", "")));

            // Act and Assert: not free.
            assertThat(isFree(event("e1", DAY, "needs-action", ""), "UTC")).isFalse();
        }

        @Test
        @DisplayName("The event itself does not, when the calendar has it already")
        void sameEvent_isFree() {
            // Arrange: only that event.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "accepted", "")));

            // Act and Assert: free.
            assertThat(isFree(event("e1", DAY, "needs-action", ""), "UTC")).isTrue();
        }

        @Test
        @DisplayName("Another event the user declined does not")
        void declinedEvent_isFree() {
            // Arrange: a meeting they do not go to.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e2", DAY, "declined", "")));

            // Act and Assert: free.
            assertThat(isFree(event("e1", DAY, "needs-action", ""), "UTC")).isTrue();
        }

        @ParameterizedTest(name = "{0} to {1}: {2}")
        @CsvSource({"2026-12-28T07:00:00Z,2026-12-28T08:00:00Z,true", "2026-12-28T09:00:00Z,2026-12-28T10:00:00Z,true",
                "2026-12-28T07:00:00Z,2026-12-28T08:01:00Z,false"})
        @DisplayName("One that ends when the other starts leaves the user free")
        void neighbour_isFree(String start, String end, boolean isFree) {
            // Arrange: a meeting right before or after.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(meetingAt(start, end)));

            // Act and Assert: only an overlap counts.
            assertThat(isFree(event("e1", DAY, "needs-action", ""), "UTC")).isEqualTo(isFree);
        }

        @ParameterizedTest(name = "{0} to {1}: {2}")
        @CsvSource({"2026-12-28T08:00:00Z,2026-12-28T09:00:00Z,false",
                "2026-12-28T07:00:00Z,2026-12-28T08:00:00Z,true"})
        @DisplayName("An invitation without a length meets what starts at the same time")
        void invitationWithoutLength_meetsWhatStartsThen(String start, String end, boolean isFree) {
            // Arrange: a meeting that starts or ends when the invitation is for.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(meetingAt(start, end)));
            String invitation = event("e1", DAY, "needs-action", "").replace(DAY + "T09:00:00Z", DAY + "T08:00:00Z");

            // Act and Assert: only the one that is not over yet takes the time.
            assertThat(isFree(invitation, "UTC")).isEqualTo(isFree);
        }

        @ParameterizedTest(name = "{0}: {2}")
        @CsvSource({"2026-12-27T21:30:00Z,2026-12-27T22:00:00Z,false",
                "2026-12-28T21:30:00Z,2026-12-28T22:00:00Z,true"})
        @DisplayName("A whole day is the day of the user, not that of the server")
        void wholeDay_isTheUsersDay(String start, String end, boolean isFree) {
            // Arrange: half past midnight in Istanbul, on that day or on the next one.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(meetingAt(start, end)));

            // Act and Assert: three hours before the day of the server.
            assertThat(isFree(wholeDay("e1"), "Europe/Istanbul")).isEqualTo(isFree);
        }

        @Test
        @DisplayName("Another whole day takes that day")
        void otherWholeDay_isBusy() {
            // Arrange: a holiday.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(wholeDay("e2")));

            // Act and Assert: not free.
            assertThat(isFree(wholeDay("e1"), "Europe/Istanbul")).isFalse();
        }

        @Test
        @DisplayName("The server is asked for a day more on both sides, because it counts whole days in UTC")
        void period_hasADayMore() {
            // Act: compare.
            isFree(event("e1", DAY, "needs-action", ""), ZoneOffset.UTC.getId());

            // Assert: the period it was asked for.
            JsonNode filter = bench.stalwart.callsOf("CalendarEvent/query").getFirst().path("filter");
            assertThat(filter.path("after").asString()).isEqualTo("2026-12-27T08:00:00");
            assertThat(filter.path("before").asString()).isEqualTo("2026-12-29T09:00:00");
        }
    }

    @Nested
    @DisplayName("Answering it")
    class Answer {

        private EventAnswer accept() {
            OpenMailboxes mailboxes = bench.accessHelper.open();
            MailInvitation invitation = helper.find(mailboxes, bench.mailLocator.find(mailboxes, "own.m1"))
                    .orElseThrow();
            return helper.answer(mailboxes, invitation, "accepted");
        }

        private JsonNode changesOfEvent() {
            return bench.stalwart.callsOf("CalendarEvent/set").getLast().path("update").path("e1");
        }

        @BeforeEach
        void setUp() {
            bench.stalwart.answerMethod("CalendarEvent/set", "{\"updated\":{\"e1\":null}}");
        }

        @Test
        @DisplayName("Only the user's own answer in the calendar changes")
        void answer_isSaved() {
            // Arrange: the server put the invitation in the calendar.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "needs-action", "")));

            // Act: accept it.
            accept();

            // Assert: the slash in the user's id is escaped, because the change is named by a path.
            assertThat(changesOfEvent().toString())
                    .isEqualTo("{\"participants/p~12/participationStatus\":\"accepted\"}");
        }

        @Test
        @DisplayName("The answer the user gave before is kept for the undo")
        void earlierAnswer_isReturned() {
            // Arrange: they had declined.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "declined", "")));

            // Act and Assert: the event by the id every calendar knows.
            assertThat(accept()).isEqualTo(new EventAnswer("uid-e1", "declined"));
        }

        @Test
        @DisplayName("A calendar that does not say what the user answered has no answer yet")
        void missingStatus_isNoAnswer() {
            // Arrange: the field is not there.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "needs-action", "")
                    .replace("\"participationStatus\":\"needs-action\",", "")));

            // Act and Assert: the undo asks again.
            assertThat(accept().status()).isEqualTo("needs-action");
        }

        @Test
        @DisplayName("An event the calendar does not have yet is added first")
        void missingEvent_isAdded() {
            // Arrange: the server did not trust the sender.
            bench.stalwart.answerMethod("Calendar/get", "{\"list\":[{\"id\":\"c1\",\"isDefault\":true}]}");
            bench.stalwart.answerMethod("CalendarEvent/get", listed(), listed(event("e1", DAY, "needs-action", "")));
            bench.stalwart.answerMethod("CalendarEvent/set", "{\"created\":{\"event\":{\"id\":\"e1\"}}}",
                    "{\"updated\":{\"e1\":null}}");

            // Act: accept it.
            accept();

            // Assert: added, and then answered.
            assertThat(bench.stalwart.callsOf("CalendarEvent/set")).hasSize(2);
            assertThat(changesOfEvent()).hasSize(1);
        }

        @Test
        @DisplayName("An event the organizer took the user off cannot be answered")
        void uninvitedUser_isRefused() {
            // Arrange: the calendar has the later version.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "needs-action", "")
                    .replace("Ayla@example.test", "can@example.test")));

            // Act and Assert: there is no answer of the user to change.
            assertThatThrownBy(this::accept).isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("no invitation");
            assertThat(bench.stalwart.callsOf("CalendarEvent/set")).isEmpty();
        }

        @Test
        @DisplayName("An event that was deleted meanwhile cannot be answered")
        void deletedEvent_isRefused() {
            // Arrange: gone between the look and the answer.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "needs-action", "")));
            bench.stalwart.answerMethod("CalendarEvent/set", "{\"notUpdated\":{\"e1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: the organizer was not told.
            assertThatThrownBy(this::accept).isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Giving an earlier answer again")
    class Restore {

        @Test
        @DisplayName("The event has the answer again")
        void earlierAnswer_isGiven() {
            // Arrange: the user accepted meanwhile.
            bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", DAY, "accepted", "")));
            bench.stalwart.answerMethod("CalendarEvent/set", "{\"updated\":{\"e1\":null}}");

            // Act: give the first answer again.
            helper.restore(bench.accessHelper.open(), new EventAnswer("uid-e1", "needs-action"));

            // Assert: that one, for this user.
            assertThat(bench.stalwart.callsOf("CalendarEvent/set").getFirst().path("update").path("e1").toString())
                    .isEqualTo("{\"participants/p~12/participationStatus\":\"needs-action\"}");
        }

        @Test
        @DisplayName("An event that is gone has no answer to give again")
        void missingEvent_isRefused() {
            // Act and Assert: the calendar is empty.
            assertThatThrownBy(() -> helper.restore(bench.accessHelper.open(), new EventAnswer("uid-e1", "accepted")))
                    .isInstanceOf(NotFoundException.class).hasMessageContaining("no invitation");
        }

        @ParameterizedTest(name = "event={0}, status={1}")
        @CsvSource({"uid-e1,delegated", "uid-e1,", ",accepted", "'uid\n-e1',accepted"})
        @DisplayName("A changed token gives no answer")
        void changedAnswer_isRefused(String uid, String status) {
            // Act and Assert: refused before the calendar is asked.
            assertThatThrownBy(() -> helper.restore(bench.accessHelper.open(), new EventAnswer(uid, status)))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("CalendarEvent/query")).isEmpty();
        }
    }
}
