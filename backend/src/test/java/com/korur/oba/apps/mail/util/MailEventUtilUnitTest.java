package com.korur.oba.apps.mail.util;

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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartDuration;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("What an event means for the user")
class MailEventUtilUnitTest {

    private static final String AYLA = "ayla@example.test";
    private static final String BERK = "berk@example.test";

    /** An event to which Berk invited Ayla. */
    private static StalwartCalendarEvent event(String answer, String more) {
        return read(MailTestBench.event("e1", "2026-12-28", answer, more));
    }

    private static StalwartCalendarEvent read(String event) {
        return JsonMapper.builder().build().readValue(event, StalwartCalendarEvent.class);
    }

    @Nested
    @DisplayName("Finding the user in it")
    class FindParticipant {

        @Test
        @DisplayName("Somebody who was invited is found, however their address is written")
        void invitedUser_isFound() {
            // Act and Assert: under the event's own id of her.
            assertThat(MailEventUtil.findParticipant(event("accepted", ""), AYLA).orElseThrow().getKey())
                    .isEqualTo("p/2");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"berk@example.test", "can@example.test"})
        @DisplayName("The organizer and a stranger were not invited")
        void otherAddress_isNotFound(String address) {
            // Act and Assert: nobody.
            assertThat(MailEventUtil.findParticipant(event("accepted", ""), address)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding the calendar file of a mail")
    class FindCalendarFile {

        private static final long LIMIT = MailboxConstant.TEXT_MAX_BYTES;

        private static StalwartEmail mail(StalwartEmailPart... files) {
            return JsonMapper.builder().build().convertValue(Map.of("id", "m1", "attachments", List.of(files)),
                    StalwartEmail.class);
        }

        private static StalwartEmailPart file(String blobId, String type, long size) {
            return new StalwartEmailPart("1", blobId, size, "invite.ics", type);
        }

        @Test
        @DisplayName("The first one among its files is the invitation")
        void calendarFile_isFound() {
            // Arrange: another file before it, and a second calendar file behind it.
            StalwartEmail mail = mail(file("b1", "application/pdf", 10), file("b2", "Text/Calendar", LIMIT),
                    file("b3", "text/calendar", 10));

            // Act and Assert: however its type is written.
            assertThat(MailEventUtil.findCalendarFile(mail)).map(StalwartEmailPart::blobId).contains("b2");
        }

        @Test
        @DisplayName("One that is far too large is not read")
        void hugeFile_isLeftOut() {
            // Act and Assert: a stranger could send anything.
            assertThat(MailEventUtil.findCalendarFile(mail(file("b1", "text/calendar", LIMIT + 1)))).isEmpty();
        }

        @Test
        @DisplayName("A mail without files has none")
        void noFiles_areNoInvitation() {
            // Act and Assert: most mails.
            assertThat(MailEventUtil.findCalendarFile(mail())).isEmpty();
        }
    }

    @Nested
    @DisplayName("Whether it asks the user to come")
    class IsInvitationTo {

        @Test
        @DisplayName("A request to a participant does")
        void request_asksTheParticipant() {
            // Act and Assert: Ayla can answer.
            assertThat(MailEventUtil.isInvitationTo(event("needs-action", ""), AYLA)).isTrue();
        }

        @Test
        @DisplayName("It does not ask the organizer")
        void request_doesNotAskTheOrganizer() {
            // Act and Assert: Berk sent it.
            assertThat(MailEventUtil.isInvitationTo(event("needs-action", ""), BERK)).isFalse();
        }

        @Test
        @DisplayName("One that was called off does not")
        void cancelledEvent_doesNotAsk() {
            // Act and Assert: nothing to come to.
            assertThat(MailEventUtil.isInvitationTo(event("needs-action", ",\"status\":\"cancelled\""), AYLA))
                    .isFalse();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(quoteCharacter = '`', delimiter = '|', value = {
                "the answer of a participant | \"method\":\"request\" | \"method\":\"reply\"",
                "no id | \"uid\":\"uid-e1\", | ``", "an empty id | \"uid\":\"uid-e1\" | \"uid\":\" \"",
                "no start | \"utcStart\":\"2026-12-28T08:00:00Z\", | ``",
                "no end | \"utcEnd\":\"2026-12-28T09:00:00Z\", | ``"})
        @DisplayName("A file that asks nothing, or that no calendar can place, does not")
        void otherFile_doesNotAsk(String name, String part, String replacement) {
            // Arrange: an invitation with one part changed.
            StalwartCalendarEvent event = read(MailTestBench.event("e1", "2026-12-28", "needs-action", "")
                    .replace(part, replacement));

            // Act and Assert: nothing to answer.
            assertThat(MailEventUtil.isInvitationTo(event, AYLA)).isFalse();
        }
    }

    @Nested
    @DisplayName("Whether it takes place for the user")
    class IsAttended {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"accepted,true", "needs-action,true", "declined,false"})
        @DisplayName("It does until the user declines it")
        void answer_decides(String answer, boolean isAttended) {
            // Act and Assert: by the user's own answer.
            assertThat(MailEventUtil.isAttended(event(answer, ""), AYLA)).isEqualTo(isAttended);
        }

        @Test
        @DisplayName("One that was called off does not")
        void cancelledEvent_isNotAttended() {
            // Act and Assert: although Ayla accepted it.
            assertThat(MailEventUtil.isAttended(event("accepted", ",\"status\":\"cancelled\""), AYLA)).isFalse();
        }

        @Test
        @DisplayName("One without a time does not")
        void eventWithoutTime_isNotAttended() {
            // Arrange: only a note.
            StalwartCalendarEvent event = read(MailTestBench.event("e1", "2026-12-28", "accepted", "")
                    .replace("\"utcStart\":\"2026-12-28T08:00:00Z\",", ""));

            // Act and Assert: it takes place at no time.
            assertThat(MailEventUtil.isAttended(event, AYLA)).isFalse();
        }

        @Test
        @DisplayName("One marked as free does")
        void freeEvent_isAttended() {
            // Act and Assert: such as a birthday, which takes no time.
            assertThat(MailEventUtil.isAttended(event("accepted", ",\"freeBusyStatus\":\"free\""), AYLA)).isTrue();
        }
    }

    @Nested
    @DisplayName("Whether it takes the user's time")
    class IsBusy {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"accepted,true", "needs-action,true", "declined,false"})
        @DisplayName("It does until the user declines it")
        void answer_decides(String answer, boolean isBusy) {
            // Act and Assert: by the user's own answer.
            assertThat(MailEventUtil.isBusy(event(answer, ""), AYLA)).isEqualTo(isBusy);
        }

        @Test
        @DisplayName("It does when nobody was invited")
        void ownEvent_takesTime() {
            // Act and Assert: something the user planned alone.
            assertThat(MailEventUtil.isBusy(event("accepted", ""), "can@example.test")).isTrue();
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"freeBusyStatus,free", "status,cancelled"})
        @DisplayName("One marked as free, and one that was called off, does not")
        void freeEvent_takesNoTime(String field, String value) {
            // Act and Assert: the user can come elsewhere.
            assertThat(MailEventUtil.isBusy(event("accepted", ",\"" + field + "\":\"" + value + "\""), AYLA))
                    .isFalse();
        }
    }

    @Nested
    @DisplayName("An event and a period")
    class IsWithin {

        private static final Instant FROM = Instant.parse("2026-12-28T08:00:00Z");
        private static final Instant TO = Instant.parse("2026-12-28T10:00:00Z");

        @ParameterizedTest(name = "{0} to {1}")
        @CsvSource({"07:00,08:00,false", "07:00,08:01,true", "08:00,08:00,true", "09:59,11:00,true",
                "10:00,11:00,false", "07:00,11:00,true"})
        @DisplayName("One with a time has a part in it unless it ends before or starts after")
        void timedEvent_countsWhereItLies(String start, String end, boolean isWithin) {
            // Arrange: an event of that day.
            StalwartCalendarEvent event = new StalwartCalendarEvent("e1", "u1", "Demo", null, null,
                    Instant.parse("2026-12-28T" + start + ":00Z"), Instant.parse("2026-12-28T" + end + ":00Z"), null,
                    null, null, null, null, null, null, null);

            // Act and Assert: the end of the period is no part of it.
            assertThat(MailEventUtil.isWithin(event, FROM, TO, ZoneOffset.UTC)).isEqualTo(isWithin);
        }

        @ParameterizedTest(name = "{0} to {1}")
        @CsvSource({"08:00,09:00,true", "07:59,09:00,true", "07:00,08:00,false", "08:00,08:00,true",
                "08:01,09:00,false"})
        @DisplayName("A period without a length is the instant it starts at")
        void emptyPeriod_isAnInstant(String start, String end, boolean isWithin) {
            // Arrange: an event of that day.
            StalwartCalendarEvent event = new StalwartCalendarEvent("e1", "u1", "Demo", null, null,
                    Instant.parse("2026-12-28T" + start + ":00Z"), Instant.parse("2026-12-28T" + end + ":00Z"), null,
                    null, null, null, null, null, null, null);

            // Act and Assert: eight o'clock and not a minute more.
            assertThat(MailEventUtil.isWithin(event, FROM, FROM, ZoneOffset.UTC)).isEqualTo(isWithin);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"UTC,true", "Pacific/Kiritimati,false"})
        @DisplayName("One of a whole day is on the day of the user")
        void wholeDay_isTheUsersDay(String zone, boolean isWithin) {
            // Arrange: the 28th, which is over at ten in the morning in UTC on the first island.
            StalwartCalendarEvent event = new StalwartCalendarEvent("e1", "u1", "Demo", null, null, FROM, TO,
                    LocalDateTime.parse("2026-12-28T00:00:00"), StalwartDuration.parse("P1D"), true, null, null, null,
                    null, null);

            // Act and Assert: a period that begins there after that midnight.
            assertThat(MailEventUtil.isWithin(event, TO, TO.plusSeconds(60), ZoneId.of(zone))).isEqualTo(isWithin);
        }
    }
}
