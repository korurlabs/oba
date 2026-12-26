package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxEventQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxEventPlace;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

import static com.korur.oba.apps.mail.integration.RealStalwartServer.AYLA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Calendar and invitations on a real Stalwart")
class RealStalwartCalendarIT extends AbstractRealStalwartIT {


    /** Puts an event in Ayla's calendar, which the app itself cannot do. */
    private static void put(String title, String start, String duration, Map<String, Object> more)
            throws IOException, InterruptedException {
        String token = server.issuer.token(AYLA);
        String account = accountId(AYLA);
        String calendar = server.jmap(token, CALENDARS, "Calendar/get", Map.of("accountId", account))
                .path("list").path(0).path("id").asString("");
        Map<String, Object> event = new HashMap<>(more);
        event.put("@type", "Event");
        event.put("calendarIds", Map.of(calendar, true));
        event.put("title", title);
        event.put("start", start);
        event.put("duration", duration);
        JsonNode answer = server.jmap(token, CALENDARS, "CalendarEvent/set",
                Map.of("accountId", account, "create", Map.of("new", event)));
        assertThat(answer.has("created")).as(answer.toString()).isTrue();
    }

    /** The events with a title in the seven days from a date, in UTC. */
    private static List<MailboxEventResponse> events(String firstDay, String title) {
        MailboxEventQueryRequest week = new MailboxEventQueryRequest();
        week.setFrom(Instant.parse(firstDay + "T00:00:00Z"));
        week.setTo(week.getFrom().plus(7, ChronoUnit.DAYS));
        List<MailboxEventResponse> found = new ArrayList<>();
        for (MailboxEventResponse event : bench.calendarService.listEvents(week)) {
            if (title.equals(event.title())) {
                found.add(event);
            }
        }
        return found;
    }

    private static String invitation(String uid, String title, String times) {
        return """
                BEGIN:VCALENDAR
                VERSION:2.0
                PRODID:-//outside//test//EN
                METHOD:REQUEST
                BEGIN:VEVENT
                UID:%s
                DTSTAMP:20261224T000000Z
                SEQUENCE:0
                %s
                SUMMARY:%s
                ORGANIZER;CN=Sam Sender:mailto:sam@outside.example
                ATTENDEE;CN=Sam Sender;PARTSTAT=ACCEPTED:mailto:sam@outside.example
                ATTENDEE;CN=Ayla;PARTSTAT=NEEDS-ACTION;RSVP=TRUE:mailto:ayla@test.example
                END:VEVENT
                END:VCALENDAR
                """.formatted(uid, times, title);
    }

    // The way the large mail services send one: the calendar is another form of the text.
    private static MailboxMessageSummaryResponse invite(String uid, String title, String times) throws IOException {
        return receive(MailboxView.INBOX, AYLA, title, """
                MIME-Version: 1.0
                Content-Type: multipart/alternative; boundary=b

                --b
                Content-Type: text/plain

                You are invited.
                --b
                Content-Type: text/calendar; charset=utf-8; method=REQUEST

                %s
                --b--
                """.formatted(invitation(uid, title, times)));
    }

    private static int repliesOf(String uid) {
        int replies = 0;
        for (StalwartSmtpSink.Delivered mail : server.sink.delivered()) {
            if (mail.recipients().contains("sam@outside.example") && mail.source().contains(uid)) {
                replies++;
            }
        }
        return replies;
    }

    @Nested
    @DisplayName("listEvents: the events of a week")
    class ListEvents {

        @Test
        @DisplayName("An event names the mail that invited the user, and no other mail with the same title")
        void invitedEvent_namesItsMail() throws IOException {
            // Arrange: an accepted invitation, a newer mail with its title, and an invitation to another meeting.
            String times = "DTSTART:20270112T%s0000Z\nDTEND:20270112T%s0000Z";
            MailboxMessageSummaryResponse row = invite("inv-mail", "Budget round", times.formatted("09", "10"));
            MailboxMessageSummaryResponse other = invite("inv-mail-2", "Round budget", times.formatted("12", "13"));
            receive(MailboxView.INBOX, AYLA, "Re: Budget round", "\nHi\n");
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);
            bench.changeService.answerInvitation(other.id(), MailboxInvitationAnswer.ACCEPTED);

            // Act and Assert: the search knows a new mail a moment later.
            RealStalwartBench.waitFor("the mail of the event", () -> events("2027-01-11", "Budget round").getFirst()
                    .invitation().mailId() != null);
            assertThat(events("2027-01-11", "Budget round").getFirst().invitation().mailId()).isEqualTo(row.id());
            assertThat(events("2027-01-11", "Round budget").getFirst().invitation().mailId()).isEqualTo(other.id());
        }

        @Test
        @DisplayName("An event does not name the mail that invited the user once that mail is in the bin")
        void deletedMail_isNotNamed() throws IOException {
            // Arrange: an accepted invitation, whose mail the search knows.
            MailboxMessageSummaryResponse row = invite("inv-binned", "Binned round",
                    "DTSTART:20270119T090000Z\nDTEND:20270119T100000Z");
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);
            RealStalwartBench.waitFor("the mail of the event", () -> events("2027-01-18", "Binned round").getFirst()
                    .invitation().mailId() != null);

            // Act: delete the mail.
            bench.changeService.deleteMail(row.id());

            // Assert: the event is still there, without a mail.
            assertThat(events("2027-01-18", "Binned round")).singleElement()
                    .satisfies(event -> assertThat(event.invitation().mailId()).isNull());
        }

        @Test
        @DisplayName("An event does not name the mail that invited the user once that mail is in Blocked")
        void blockedMail_isNotNamed() throws IOException {
            // Arrange: an accepted invitation, whose mail the search knows.
            MailboxMessageSummaryResponse row = invite("inv-blocked", "Blocked round",
                    "DTSTART:20270126T090000Z\nDTEND:20270126T100000Z");
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);
            RealStalwartBench.waitFor("the mail of the event", () -> events("2027-01-25", "Blocked round").getFirst()
                    .invitation().mailId() != null);

            // Act: block the mail.
            bench.changeService.moveMail(row.id(), MailboxFolder.BLOCKED);

            // Assert: the event is still there, without a mail to answer it in.
            assertThat(events("2027-01-25", "Blocked round")).singleElement()
                    .satisfies(event -> assertThat(event.invitation().mailId()).isNull());
        }

        @Test
        @DisplayName("Events carry their instants, whatever zone they were written in, and their place")
        void otherZones_keepTheirInstants() throws IOException, InterruptedException {
            // Arrange: one in Amsterdam at an address, and one in New York online.
            put("Amsterdam", "2026-12-29T10:00:00", "PT1H", Map.of("timeZone", "Europe/Amsterdam",
                    "locations", Map.of("l", Map.of("@type", "Location", "name", "Room 1"))));
            put("New York", "2026-12-29T10:00:00", "PT30M", Map.of("timeZone", "America/New_York",
                    "virtualLocations", Map.of("v", Map.of("@type", "VirtualLocation", "uri",
                            "https://meet.example/x"))));

            // Act: list the week.
            MailboxEventResponse amsterdam = events("2026-12-28", "Amsterdam").getFirst();
            MailboxEventResponse newYork = events("2026-12-28", "New York").getFirst();

            // Assert: the instants and the places.
            assertThat(amsterdam.startsAt()).isEqualTo(Instant.parse("2026-12-29T09:00:00Z"));
            assertThat(amsterdam.endsAt()).isEqualTo(Instant.parse("2026-12-29T10:00:00Z"));
            assertThat(amsterdam.place()).isEqualTo(MailboxEventPlace.OFFICE);
            assertThat(amsterdam.placeName()).isEqualTo("Room 1");
            assertThat(amsterdam.joinUrl()).isNull();
            assertThat(newYork.startsAt()).isEqualTo(Instant.parse("2026-12-29T15:00:00Z"));
            assertThat(newYork.place()).isEqualTo(MailboxEventPlace.CHAT);
            assertThat(newYork.placeName()).isEmpty();
            assertThat(newYork.joinUrl()).isEqualTo("https://meet.example/x");
        }

        @Test
        @DisplayName("An accepted invitation shows the room and the link that came in its calendar file")
        void acceptedInvitation_hasItsRoomAndLink() throws IOException {
            // Arrange: a file with both, as other calendars write them.
            MailboxMessageSummaryResponse row = invite("inv-place", "Placed round",
                    "DTSTART:20270202T090000Z\nDTEND:20270202T100000Z\nLOCATION:Room 7\\, second floor\n"
                            + "CONFERENCE;VALUE=URI;FEATURE=VIDEO;LABEL=Join:https://meet.example/placed");

            // Act: accept it.
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);

            // Assert: both are in the calendar.
            assertThat(events("2027-02-01", "Placed round")).singleElement().satisfies(event -> {
                assertThat(event.placeName()).isEqualTo("Room 7, second floor");
                assertThat(event.joinUrl()).isEqualTo("https://meet.example/placed");
            });
        }

        @Test
        @DisplayName("An event for a whole day carries its date and no instant")
        void wholeDayEvent_carriesItsDate() throws IOException, InterruptedException {
            // Arrange: one for a whole day, without a place.
            put("Whole day", "2026-12-30T00:00:00", "P1D", Map.of("showWithoutTime", true));

            // Act: list the week.
            MailboxEventResponse wholeDay = events("2026-12-28", "Whole day").getFirst();

            // Assert: it starts and ends on that day.
            assertThat(wholeDay.isAllDay()).isTrue();
            assertThat(wholeDay.startsAt()).isNull();
            assertThat(wholeDay.startDate()).isEqualTo(LocalDate.parse("2026-12-30"));
            assertThat(wholeDay.endDate()).isEqualTo(LocalDate.parse("2026-12-30"));
            assertThat(wholeDay.place()).isEqualTo(MailboxEventPlace.PRIVATE);
        }

        @Test
        @DisplayName("A repeating event shows each time, at the same local hour across the change to summer time")
        void repeatingEvent_showsEachTime() throws IOException, InterruptedException {
            // Arrange: three days in a row, and every Monday into summer time.
            put("Daily", "2027-02-02T14:00:00", "PT1H", Map.of("timeZone", "Etc/UTC",
                    "recurrenceRule", Map.of("frequency", "daily", "count", 3)));
            put("Mondays", "2027-03-22T10:00:00", "PT1H", Map.of("timeZone", "Europe/Amsterdam",
                    "recurrenceRule", Map.of("frequency", "weekly", "count", 3)));

            // Act: list the weeks.
            List<MailboxEventResponse> daily = events("2027-02-01", "Daily");
            List<MailboxEventResponse> winter = events("2027-03-22", "Mondays");
            List<MailboxEventResponse> change = events("2027-03-29", "Mondays");
            List<MailboxEventResponse> summer = events("2027-04-05", "Mondays");

            // Assert: each occurrence on its own.
            assertThat(daily).extracting(MailboxEventResponse::startsAt).containsExactly(
                    Instant.parse("2027-02-02T14:00:00Z"), Instant.parse("2027-02-03T14:00:00Z"),
                    Instant.parse("2027-02-04T14:00:00Z"));
            assertThat(daily).extracting(MailboxEventResponse::id).doesNotHaveDuplicates();
            assertThat(winter).extracting(MailboxEventResponse::startsAt)
                    .containsExactly(Instant.parse("2027-03-22T09:00:00Z"));
            assertThat(change).extracting(MailboxEventResponse::startsAt)
                    .containsExactly(Instant.parse("2027-03-29T08:00:00Z"));
            assertThat(summer).extracting(MailboxEventResponse::startsAt)
                    .containsExactly(Instant.parse("2027-04-05T08:00:00Z"));
            assertThat(events("2027-04-12", "Mondays")).isEmpty();
        }

        @Test
        @DisplayName("A cancelled event is not shown")
        void cancelledEvent_isNotShown() throws IOException, InterruptedException {
            // Arrange: called off.
            put("Off", "2027-04-20T10:00:00", "PT1H", Map.of("timeZone", "Etc/UTC", "status", "cancelled"));

            // Act and Assert: the week is empty.
            assertThat(events("2027-04-19", "Off")).isEmpty();
        }
    }

    @Nested
    @DisplayName("answerInvitation: accepting and declining")
    class AnswerInvitation {

        @Test
        @DisplayName("Behind the answer: the server adds a parsed invitation, finds it, and tells the organizer")
        void addedInvitation_canBeAnswered() throws IOException {
            // Arrange: the calendar file of an invitation in a mail.
            MailboxMessageSummaryResponse row = invite("inv-steps", "Steps",
                    "DTSTART:20270315T090000Z\nDTEND:20270315T100000Z");
            String file = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC).attachments().getFirst().id();
            String token = server.issuer.token(AYLA);
            String account = accountId(AYLA);

            // Act: add it, find it, and accept it as the participant with Ayla's address.
            bench.calendarClient.addInvitation(token, account, file);
            StalwartCalendarEvent event = bench.calendarClient.findEvent(token, account, "inv-steps").orElseThrow();
            String participant = "";
            for (Map.Entry<String, StalwartParticipant> entry : event.participants().entrySet()) {
                if (entry.getValue().address().equalsIgnoreCase(AYLA)) {
                    participant = entry.getKey();
                }
            }
            boolean isFound = bench.calendarClient.answerEvent(token, account, event.id(), participant, "accepted");

            // Assert: the stored event has its instants, and the answer left.
            assertThat(isFound).isTrue();
            assertThat(event.utcStart()).isEqualTo(Instant.parse("2027-03-15T09:00:00Z"));
            RealStalwartBench.waitFor("the organizer hears of it", () -> repliesOf("inv-steps") == 1);
            bench.calendarClient.answerEvent(token, account, event.id(), participant, "needs-action");
            assertThat(events("2027-03-15", "Steps")).singleElement()
                    .satisfies(shown -> assertThat(shown.invitation().answer()).isNull());
        }

        @Test
        @DisplayName("An invitation is shown with its time, accepted, and the organizer hears it")
        void acceptedInvitation_isHeardByTheOrganizer() throws IOException {
            // Arrange: the invitation, opened.
            MailboxMessageSummaryResponse row = invite("inv-accept", "Review",
                    "DTSTART:20270111T090000Z\nDTEND:20270111T100000Z");
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Act: accept it.
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);

            // Assert: shown before, marked in the list and in the calendar after, and the organizer told.
            assertThat(mail.invitation()).isNotNull();
            assertThat(mail.invitation().startsAt()).isEqualTo(Instant.parse("2027-01-11T09:00:00Z"));
            assertThat(mail.invitation().isFree()).isTrue();
            assertThat(find(MailboxView.INBOX, "Review").getFirst().answer()).isEqualTo(MailboxAnswer.ACCEPTED);
            assertThat(events("2027-01-11", "Review")).singleElement()
                    .satisfies(event -> assertThat(event.invitation().answer())
                            .isEqualTo(MailboxInvitationAnswer.ACCEPTED));
            RealStalwartBench.waitFor("the organizer hears of it", () -> repliesOf("inv-accept") == 1);
        }

        @Test
        @DisplayName("An answer that is taken back leaves the invitation open, and the organizer hears that too")
        void undoneAnswer_isHeardByTheOrganizer() throws IOException {
            // Arrange: an accepted invitation, of which the organizer knows.
            MailboxMessageSummaryResponse row = invite("inv-undone", "Retrospective",
                    "DTSTART:20270113T090000Z\nDTEND:20270113T100000Z");
            String undoToken = bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED)
                    .undoToken();
            RealStalwartBench.waitFor("the organizer hears of it", () -> repliesOf("inv-undone") == 1);

            // Act: take it back.
            bench.changeService.undoChange(undoToken);

            // Assert: no answer in the list or in the calendar, and the organizer told.
            assertThat(find(MailboxView.INBOX, "Retrospective").getFirst().answer()).isNull();
            assertThat(events("2027-01-11", "Retrospective")).singleElement()
                    .satisfies(event -> assertThat(event.invitation().answer()).isNull());
            RealStalwartBench.waitFor("the organizer hears of the undo", () -> repliesOf("inv-undone") == 2);
        }

        @Test
        @DisplayName("A declined invitation leaves the week, and the organizer hears it")
        void declinedInvitation_leavesTheWeek() throws IOException {
            // Arrange: an invitation in a zone of its own.
            MailboxMessageSummaryResponse row = invite("inv-decline", "Lunch",
                    "DTSTART;TZID=Europe/Amsterdam:20270118T120000\nDTEND;TZID=Europe/Amsterdam:20270118T130000");
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Act: decline it.
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.DECLINED);

            // Assert: the right instant, and gone.
            assertThat(mail.invitation().startsAt()).isEqualTo(Instant.parse("2027-01-18T11:00:00Z"));
            assertThat(find(MailboxView.INBOX, "Lunch").getFirst().answer()).isEqualTo(MailboxAnswer.DECLINED);
            assertThat(events("2027-01-18", "Lunch")).isEmpty();
            RealStalwartBench.waitFor("the organizer hears of it", () -> repliesOf("inv-decline") == 1);
        }

        @Test
        @DisplayName("An invitation for a whole day is read with its date and can be accepted")
        void wholeDay_isAccepted() throws IOException {
            // Arrange: a whole day, which has no hour.
            MailboxMessageSummaryResponse row = invite("inv-day", "Offsite",
                    "DTSTART;VALUE=DATE:20270127\nDTEND;VALUE=DATE:20270128");

            // Act: open and accept it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);

            // Assert: it starts and ends on that day, and is in the calendar.
            assertThat(mail.invitation().isAllDay()).isTrue();
            assertThat(mail.invitation().startDate()).isEqualTo(LocalDate.parse("2027-01-27"));
            assertThat(mail.invitation().endDate()).isEqualTo(LocalDate.parse("2027-01-27"));
            assertThat(events("2027-01-25", "Offsite")).hasSize(1);
        }

        @Test
        @DisplayName("An invitation that repeats is accepted for every time")
        void repeatingInvitation_isAcceptedForEveryTime() throws IOException {
            // Arrange: three Fridays.
            MailboxMessageSummaryResponse row = invite("inv-weekly", "Demo",
                    "DTSTART:20270205T150000Z\nDTEND:20270205T160000Z\nRRULE:FREQ=WEEKLY;COUNT=3");

            // Act: open and accept it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);
            bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED);

            // Assert: the mail shows the first Friday, and the third one is accepted too.
            assertThat(mail.invitation().startsAt()).isEqualTo(Instant.parse("2027-02-05T15:00:00Z"));
            assertThat(events("2027-02-15", "Demo")).singleElement()
                    .satisfies(event -> assertThat(event.invitation().answer())
                            .isEqualTo(MailboxInvitationAnswer.ACCEPTED));
        }

        @Test
        @DisplayName("An invitation without an id of its own can be read as a mail and not answered")
        void invitationWithoutId_isRefused() throws IOException {
            // Arrange: an invitation whose event has no id.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "No id", """
                    MIME-Version: 1.0
                    Content-Type: text/calendar; charset=utf-8; method=REQUEST

                    %s
                    """.formatted(invitation("gone", "No id",
                    "DTSTART:20270212T090000Z\nDTEND:20270212T100000Z").replace("UID:gone\n", "")));

            // Act and Assert: the mail opens without an invitation, and there is nothing to answer.
            assertThat(bench.queryService.getMail(row.id(), false, ZoneOffset.UTC).invitation()).isNull();
            assertThatThrownBy(() -> bench.changeService.answerInvitation(row.id(), MailboxInvitationAnswer.ACCEPTED))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("getMail: whether the user is free")
    class GetMail {

        @Test
        @DisplayName("An invitation at a time that is taken says the person is not free")
        void takenTime_isNotFree() throws IOException, InterruptedException {
            // Arrange: something else at that hour.
            put("Taken", "2027-03-02T09:00:00", "PT1H", Map.of("timeZone", "Etc/UTC"));
            MailboxMessageSummaryResponse row = invite("inv-busy", "Clash",
                    "DTSTART:20270302T093000Z\nDTEND:20270302T103000Z");

            // Act and Assert: not free.
            assertThat(bench.queryService.getMail(row.id(), false, ZoneOffset.UTC).invitation().isFree()).isFalse();
        }

        @Test
        @DisplayName("Whether a whole day is free depends on where the person is")
        void wholeDay_dependsOnTheUsersZone() throws IOException, InterruptedException {
            // Arrange: a meeting at one at night in Istanbul, which is still the evening before in UTC.
            put("Night call", "2027-02-10T01:00:00", "PT1H", Map.of("timeZone", "Europe/Istanbul"));
            MailboxMessageSummaryResponse row = invite("inv-day-zone", "Away day",
                    "DTSTART;VALUE=DATE:20270210\nDTEND;VALUE=DATE:20270211");

            // Act and Assert: the call is on that day in Istanbul, and on the day before in UTC.
            assertThat(bench.queryService.getMail(row.id(), false, ZoneId.of("Europe/Istanbul")).invitation().isFree())
                    .isFalse();
            assertThat(bench.queryService.getMail(row.id(), false, ZoneOffset.UTC).invitation().isFree()).isTrue();
        }
    }
}
