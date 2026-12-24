package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The calendar on Stalwart")
class StalwartCalendarClientUnitTest {

    private static final String EVENT = "{\"id\":\"e1\",\"uid\":\"u1\",\"title\":\"Demo\","
            + "\"utcStart\":\"2026-12-24T09:00:00Z\",\"utcEnd\":\"2026-12-24T10:00:00Z\",\"duration\":\"PT1H\","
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

        @Test
        @DisplayName("The period is sent in UTC, and repeating events come one by one")
        void period_isSentInUtc() {
            // Arrange: one event.
            stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
            stalwart.answerMethod("CalendarEvent/get", "{\"list\":[" + EVENT + "]}");

            // Act: list a day.
            List<StalwartCalendarEvent> events = client.listEvents("token", "acc",
                    Instant.parse("2026-12-24T00:00:00Z"), Instant.parse("2026-12-25T00:00:00Z"), 50);

            // Assert: the event, and what was asked for.
            assertThat(events).extracting(StalwartCalendarEvent::title).containsExactly("Demo");
            assertThat(events.getFirst().locations()).isEmpty();
            JsonNode query = stalwart.callsOf("CalendarEvent/query").getFirst();
            assertThat(query.path("filter").path("after").asString()).isEqualTo("2026-12-24T00:00:00");
            assertThat(query.path("expandRecurrences").asBoolean()).isTrue();
        }
    }

    @Nested
    @DisplayName("Adding an invitation")
    class AddInvitation {

        @Test
        @DisplayName("The whole event goes to the default calendar, and nobody is told")
        void invitation_isAddedQuietly() {
            // Arrange: an invitation and two calendars.
            stalwart.answerMethod("CalendarEvent/parse", "{\"parsed\":{\"b1\":[" + EVENT + "]}}");
            stalwart.answerMethod("Calendar/get", "{\"list\":[{\"id\":\"c1\"},{\"id\":\"c2\",\"isDefault\":true}]}");
            stalwart.answerMethod("CalendarEvent/set", "{\"created\":{\"event\":{\"id\":\"e9\"}}}");

            // Act: add it.
            String eventId = client.addInvitation("token", "acc", "b1");

            // Assert: fields Oba does not know are kept, those of the server are not sent.
            assertThat(eventId).isEqualTo("e9");
            JsonNode call = stalwart.callsOf("CalendarEvent/set").getFirst();
            JsonNode event = call.path("create").path("event");
            assertThat(event.path("duration").asString()).isEqualTo("PT1H");
            assertThat(event.path("calendarIds").path("c2").asBoolean()).isTrue();
            assertThat(event.has("id")).isFalse();
            assertThat(event.has("utcStart")).isFalse();
            assertThat(call.path("sendSchedulingMessages").asBoolean()).isFalse();
        }

        @Test
        @DisplayName("A file that is no invitation is a failure")
        void noInvitation_fails() {
            // Arrange: the server cannot read it.
            stalwart.answerMethod("CalendarEvent/parse", "{\"notParsable\":[\"b1\"]}");

            // Act and Assert: nothing to add, and nothing to read.
            assertThat(client.readInvitation("token", "acc", "b1")).isEmpty();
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
            stalwart.answerMethod("CalendarEvent/set", "{\"updated\":{\"e1\":null}}",
                    "{\"notUpdated\":{\"e1\":{\"type\":\"notFound\"}}}",
                    "{\"notUpdated\":{\"e1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: done, gone, and refused.
            assertThat(client.answerEvent("token", "acc", "e1", "a/b", "accepted")).isTrue();
            assertThat(client.answerEvent("token", "acc", "e1", "a/b", "accepted")).isFalse();
            assertThatThrownBy(() -> client.answerEvent("token", "acc", "e1", "a/b", "accepted"))
                    .isInstanceOf(BadGatewayException.class);
            JsonNode call = stalwart.callsOf("CalendarEvent/set").getFirst();
            assertThat(call.path("sendSchedulingMessages").asBoolean()).isTrue();
            assertThat(call.path("update").path("e1").toString())
                    .isEqualTo("{\"participants/a~1b/participationStatus\":\"accepted\"}");
        }
    }
}
