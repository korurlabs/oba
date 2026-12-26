package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The calendar on Stalwart")
class StalwartCalendarClientUnitTest {

    private static final String EVENT = "{\"id\":\"e1\",\"uid\":\"u1\",\"title\":\"Demo\","
            + "\"utcStart\":\"2026-12-24T09:00:00Z\",\"utcEnd\":\"2026-12-24T10:00:00Z\",\"duration\":\"PT1H\","
            + "\"color\":\"teal\","
            + "\"participants\":{\"p1\":{\"calendarAddress\":\"mailto:ayla@example.test\"}}}";

    private StalwartServerStub stalwart;
    private StalwartCalendarClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow("token", Map.entry("acc", "ayla@example.test"), Map.of());
        StalwartProperties properties = new StalwartProperties();
        properties.setInternalUrl(stalwart.url());
        StalwartConfig config = new StalwartConfig(new LoggingService());
        client = config.stalwartCalendarClient(config.stalwartJmapClient(RestClient.builder(), properties),
                JsonMapper.builder().build());
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Listing events")
    class ListEvents {

        private List<StalwartCalendarEvent> listDay() {
            return client.listEvents("token", "acc", Instant.parse("2026-12-24T00:00:00Z"),
                    Instant.parse("2026-12-25T00:00:00Z"), 50);
        }

        @Test
        @DisplayName("The period is sent in UTC, and repeating events come one by one")
        void period_isSentInUtc() {
            // Arrange: an empty calendar.
            stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[]}");
            stalwart.answerMethod("CalendarEvent/get", "{\"list\":[]}");

            // Act: list a day.
            listDay();

            // Assert: what was asked for.
            JsonNode query = stalwart.callsOf("CalendarEvent/query").getFirst();
            assertThat(query.path("filter").path("after").asString()).isEqualTo("2026-12-24T00:00:00");
            assertThat(query.path("filter").path("before").asString()).isEqualTo("2026-12-25T00:00:00");
            assertThat(query.path("expandRecurrences").asBoolean()).isTrue();
            assertThat(query.path("limit").asInt()).isEqualTo(50);
        }

        @Test
        @DisplayName("The events come in order of their start, whatever the server's order is")
        void events_areSorted() {
            // Arrange: two events, the later one first.
            stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e2\",\"e1\"]}");
            stalwart.answerMethod("CalendarEvent/get", "{\"list\":[{\"title\":\"Later\","
                    + "\"utcStart\":\"2026-12-24T11:00:00Z\"}," + EVENT + "]}");

            // Act and Assert: the earlier one first.
            assertThat(listDay()).extracting(StalwartCalendarEvent::title).containsExactly("Demo", "Later");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"\"utcStart\":\"tomorrow\"",
                "\"start\":\"2026-12-24T00:00:00\",\"duration\":\"long\"",
                "\"start\":\"2026-12-24T00:00:00\",\"duration\":\"P2147483647Y\""})
        @DisplayName("An event with a time nobody can read is a failure, never a wrong time")
        void unreadableTime_fails(String times) {
            // Arrange: another program wrote it.
            stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
            stalwart.answerMethod("CalendarEvent/get", "{\"list\":[{" + times + "}]}");

            // Act and Assert: refused.
            assertThatThrownBy(this::listDay).isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Reading an invitation")
    class ReadInvitation {

        private Optional<StalwartCalendarEvent> find(String times) {
            stalwart.answerMethod("CalendarEvent/parse", "{\"parsed\":{\"b1\":[{\"uid\":\"u1\",\"method\":\"request\","
                    + times + "}]}}");
            return client.readInvitation("token", "acc", "b1");
        }

        private StalwartCalendarEvent read(String times) {
            return find(times).orElseThrow();
        }

        @Test
        @DisplayName("The instants come from the local start, its time zone and the duration")
        void times_becomeInstants() {
            // Act: an hour in Amsterdam.
            StalwartCalendarEvent meeting = read("\"start\":\"2027-01-11T10:00:00\",\"duration\":\"PT1H\","
                    + "\"timeZone\":\"Europe/Amsterdam\"");

            // Assert: in winter an hour ahead of UTC.
            assertThat(meeting.utcStart()).isEqualTo("2027-01-11T09:00:00Z");
            assertThat(meeting.utcEnd()).isEqualTo("2027-01-11T10:00:00Z");
        }

        @Test
        @DisplayName("A day is a day on the clock, also in the night the clock changes")
        void clockChange_keepsTheDay() {
            // Act: a day and an hour, from noon before that night.
            StalwartCalendarEvent night = read("\"start\":\"2027-03-27T12:00:00\",\"duration\":\"P1DT1H\","
                    + "\"timeZone\":\"Europe/Amsterdam\"");

            // Assert: 13:00 in summer time.
            assertThat(night.utcEnd()).isEqualTo("2027-03-28T11:00:00Z");
        }

        @Test
        @DisplayName("Without a time zone the time is in UTC")
        void noZone_isUtc() {
            // Act and Assert: the same time.
            assertThat(read("\"start\":\"2027-01-11T10:00:00\"").utcStart()).isEqualTo("2027-01-11T10:00:00Z");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"\"start\":\"2027-01-11T10:00:00\",\"timeZone\":\"/Office/Home\"",
                "\"start\":\"soon\"", "\"start\":\"2027-01-11T10:00:00\",\"duration\":\"long\"",
                "\"start\":\"2027-01-11T10:00:00\",\"duration\":\"P2147483647Y\"", "\"title\":\"No start\""})
        @DisplayName("One with times nobody can read is no invitation, never one at a wrong time")
        void unreadableTimes_areNoInvitation(String times) {
            // Act and Assert: nothing to show.
            assertThat(find(times)).isEmpty();
        }

        @Test
        @DisplayName("A file that is no invitation holds no event")
        void noInvitation_isEmpty() {
            // Arrange: the server cannot read it.
            stalwart.answerMethod("CalendarEvent/parse", "{\"notParsable\":[\"b1\"]}");

            // Act and Assert: nothing to show.
            assertThat(client.readInvitation("token", "acc", "b1")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding out which files invite somebody")
    class ReadInvitedEvents {

        @Test
        @DisplayName("Only a request counts, and its first event is the meeting")
        void request_isAnInvitation() {
            // Arrange: a meeting with a changed occurrence, the answer of a guest, and one without an id.
            stalwart.answerMethod("CalendarEvent/parse", "{\"parsed\":{"
                    + "\"b1\":[{\"uid\":\"u1\",\"method\":\"REQUEST\"},{\"uid\":\"u9\",\"method\":\"request\"}],"
                    + "\"b2\":{\"uid\":\"u2\",\"method\":\"reply\"},\"b3\":{\"method\":\"request\"}},"
                    + "\"notParsable\":[\"b4\"]}");

            // Act and Assert: one invitation.
            assertThat(client.readInvitedEvents("token", "acc", List.of("b1", "b2", "b3", "b4")))
                    .containsExactly(Map.entry("b1", "u1"));
        }

        @Test
        @DisplayName("More files than the server reads in one call are split up, and none is lost")
        void manyFiles_areSplit() {
            // Arrange: eleven files, of which one is in each of the two calls.
            List<String> blobIds = List.of("b1", "b2", "b3", "b4", "b5", "b6", "b7", "b8", "b9", "b10", "b11");
            stalwart.answerMethod("CalendarEvent/parse",
                    "{\"parsed\":{\"b1\":{\"uid\":\"u1\",\"method\":\"request\"}}}",
                    "{\"parsed\":{\"b11\":{\"uid\":\"u11\",\"method\":\"request\"}}}");

            // Act: read them.
            Map<String, String> uids = client.readInvitedEvents("token", "acc", blobIds);

            // Assert: both are there, and no call had more than ten.
            assertThat(uids).containsOnly(Map.entry("b1", "u1"), Map.entry("b11", "u11"));
            assertThat(stalwart.callsOf("CalendarEvent/parse")).extracting(call -> call.path("blobIds").size())
                    .containsExactly(10, 1);
        }
    }

    @Nested
    @DisplayName("Finding the event of an invitation")
    class FindEvent {

        @Test
        @DisplayName("It is looked up by the id every calendar knows it by")
        void event_isFoundByItsUid() {
            // Arrange: the calendar has it.
            stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
            stalwart.answerMethod("CalendarEvent/get", "{\"list\":[" + EVENT + "]}");

            // Act: find it.
            StalwartCalendarEvent event = client.findEvent("token", "acc", "u1").orElseThrow();

            // Assert: that event.
            assertThat(event.id()).isEqualTo("e1");
            assertThat(stalwart.callsOf("CalendarEvent/query").getFirst().path("filter").path("uid").asString())
                    .isEqualTo("u1");
        }

        @Test
        @DisplayName("An invitation nobody answered yet has no event")
        void unknownEvent_isEmpty() {
            // Arrange: the calendar does not have it.
            stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[]}");
            stalwart.answerMethod("CalendarEvent/get", "{\"list\":[]}");

            // Act and Assert: nothing found.
            assertThat(client.findEvent("token", "acc", "u1")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Adding an invitation")
    class AddInvitation {

        @BeforeEach
        void setUp() {
            stalwart.answerMethod("CalendarEvent/parse", "{\"parsed\":{\"b1\":[" + EVENT + "]}}");
            stalwart.answerMethod("Calendar/get", "{\"list\":[{\"id\":\"c1\"},{\"id\":\"c2\",\"isDefault\":true}]}");
            stalwart.answerMethod("CalendarEvent/set", "{\"created\":{\"event\":{\"id\":\"e9\"}}}");
        }

        @Test
        @DisplayName("The new event has the id the server gave it, and nobody is told")
        void invitation_isAddedQuietly() {
            // Act and Assert: added without a message to the organizer.
            assertThat(client.addInvitation("token", "acc", "b1")).isEqualTo("e9");
            assertThat(stalwart.callsOf("CalendarEvent/set").getFirst().path("sendSchedulingMessages").asBoolean(true))
                    .isFalse();
        }

        @Test
        @DisplayName("Fields Oba does not know are kept, and those of the server are not sent")
        void wholeEvent_isAdded() {
            // Act: add it.
            client.addInvitation("token", "acc", "b1");

            // Assert: the event of the file.
            JsonNode event = stalwart.callsOf("CalendarEvent/set").getFirst().path("create").path("event");
            assertThat(event.path("color").asString()).isEqualTo("teal");
            assertThat(event.has("id")).isFalse();
            assertThat(event.has("utcStart")).isFalse();
        }

        @Test
        @DisplayName("It goes to the default calendar")
        void defaultCalendar_isUsed() {
            // Act: add it.
            client.addInvitation("token", "acc", "b1");

            // Assert: the second one.
            assertThat(stalwart.callsOf("CalendarEvent/set").getFirst().path("create").path("event")
                    .path("calendarIds").toString()).isEqualTo("{\"c2\":true}");
        }

        @Test
        @DisplayName("Without a default calendar it goes to the first one")
        void noDefaultCalendar_usesTheFirst() {
            // Arrange: no calendar is marked.
            stalwart.answerMethod("Calendar/get", "{\"list\":[{\"id\":\"c1\"},{\"id\":\"c2\"}]}");

            // Act: add it.
            client.addInvitation("token", "acc", "b1");

            // Assert: the first one.
            assertThat(stalwart.callsOf("CalendarEvent/set").getFirst().path("create").path("event")
                    .path("calendarIds").toString()).isEqualTo("{\"c1\":true}");
        }

        @Test
        @DisplayName("A file that is no invitation is a failure, and nothing is added")
        void noInvitation_fails() {
            // Arrange: the server cannot read it.
            stalwart.answerMethod("CalendarEvent/parse", "{\"notParsable\":[\"b1\"]}");

            // Act and Assert: nothing to add.
            assertThatThrownBy(() -> client.addInvitation("token", "acc", "b1"))
                    .isInstanceOf(BadGatewayException.class);
            assertThat(stalwart.callsOf("CalendarEvent/set")).isEmpty();
        }

        @Test
        @DisplayName("The user of a full mailbox is told so")
        void fullMailbox_isTold() {
            // Arrange: no room for the event.
            stalwart.answerMethod("CalendarEvent/set", "{\"notCreated\":{\"event\":{\"type\":\"overQuota\"}}}");

            // Act and Assert: what helps.
            assertThatThrownBy(() -> client.addInvitation("token", "acc", "b1"))
                    .isInstanceOf(ValidationException.class).hasMessageContaining("full");
        }

        @Test
        @DisplayName("An event the server refuses is a failure")
        void refusedEvent_fails() {
            // Arrange: not allowed.
            stalwart.answerMethod("CalendarEvent/set", "{\"notCreated\":{\"event\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: refused.
            assertThatThrownBy(() -> client.addInvitation("token", "acc", "b1"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Answering an event")
    class AnswerEvent {

        @Test
        @DisplayName("Only the user's own status changes, and the organizer is told")
        void answer_changesOneField() {
            // Arrange: the server takes it.
            stalwart.answerMethod("CalendarEvent/set", "{\"updated\":{\"e1\":null}}");

            // Act: accept, as a participant whose id has a slash.
            boolean isFound = client.answerEvent("token", "acc", "e1", "a/b", "accepted");

            // Assert: one field, with the slash escaped.
            assertThat(isFound).isTrue();
            JsonNode call = stalwart.callsOf("CalendarEvent/set").getFirst();
            assertThat(call.path("sendSchedulingMessages").asBoolean()).isTrue();
            assertThat(call.path("update").path("e1").toString())
                    .isEqualTo("{\"participants/a~1b/participationStatus\":\"accepted\"}");
        }

        @Test
        @DisplayName("An event that is gone is told apart from a failure")
        void goneEvent_isNotFound() {
            // Arrange: the user deleted it meanwhile.
            stalwart.answerMethod("CalendarEvent/set", "{\"notUpdated\":{\"e1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: not found.
            assertThat(client.answerEvent("token", "acc", "e1", "p1", "accepted")).isFalse();
        }

        @Test
        @DisplayName("An answer the server refuses is a failure, so nobody believes the organizer knows it")
        void refusedAnswer_fails() {
            // Arrange: not allowed.
            stalwart.answerMethod("CalendarEvent/set", "{\"notUpdated\":{\"e1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: refused.
            assertThatThrownBy(() -> client.answerEvent("token", "acc", "e1", "p1", "accepted"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }
}
