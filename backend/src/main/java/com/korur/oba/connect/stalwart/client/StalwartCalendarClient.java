package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// 3. Java SDK
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartDuration;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
import static com.korur.oba.connect.stalwart.constant.client.StalwartCalendarClientLogConstant.*;

/**
 * Reads the calendar on the Stalwart server, with the signed-in user's own token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartCalendarClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartCalendarClient.class);

    // What Oba shows of an event
    private static final List<String> EVENT_PROPERTIES = List.of(FIELD_ID, FIELD_UID, FIELD_TITLE, FIELD_DESCRIPTION,
            FIELD_METHOD, FIELD_UTC_START, FIELD_UTC_END, FIELD_START, FIELD_DURATION, FIELD_TIME_ZONE,
            FIELD_SHOW_WITHOUT_TIME, FIELD_STATUS, FIELD_FREE_BUSY_STATUS, FIELD_LOCATIONS, FIELD_VIRTUAL_LOCATIONS,
            FIELD_PARTICIPANTS);

    private final StalwartJmapClient jmapClient;
    private final StalwartAnswerReader answerReader;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param jmapClient     sends the methods
     * @param objectMapper   reads their answers
     * @param loggingService the logging service
     */
    public StalwartCalendarClient(StalwartJmapClient jmapClient, ObjectMapper objectMapper,
                                  LoggingService loggingService) {
        this.jmapClient = jmapClient;
        this.answerReader = new StalwartAnswerReader(objectMapper, loggingService);
        this.loggingService = loggingService;
    }

    /**
     * Lists the events that touch a period, each occurrence of a repeating one by itself.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the calendar's account
     * @param from        the start of the period
     * @param until       its end
     * @param limit       the most events to return
     * @return the events, in order of their start
     * @throws BadGatewayException when the times of one make no sense
     */
    public List<StalwartCalendarEvent> listEvents(String accessToken, String accountId, Instant from, Instant until,
                                                  int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENTS_LISTING, accountId, from, until);
        // The filter takes local times, which are in UTC when no time zone is named
        StalwartMethodCall findInPeriod = new StalwartMethodCall(METHOD_CALENDAR_EVENT_QUERY, Map.of(
                FIELD_ACCOUNT_ID, accountId,
                FIELD_FILTER, Map.of(FIELD_AFTER, formatWithoutZone(from), FIELD_BEFORE, formatWithoutZone(until)),
                FIELD_SORT, List.of(Map.of(FIELD_PROPERTY, FIELD_START, FIELD_IS_ASCENDING, true)),
                FIELD_EXPAND_RECURRENCES, true, FIELD_LIMIT, limit), CALL_FOUND);
        // What it reads of each, in the same request
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(findInPeriod, buildReadFound(accountId)));
        // The events in the words of Oba
        List<StalwartCalendarEvent> events = readEvents(answers.find(CALL_EVENTS));
        // The server reads them in an order of its own
        events.sort(Comparator.comparing(StalwartCalendarEvent::utcStart,
                Comparator.nullsLast(Comparator.naturalOrder())));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENTS_LISTED, events.size(), accountId);
        return events;
    }

    /**
     * Reads the event in an invitation that came by mail.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param blobId      the calendar file of the mail
     * @return the event, or empty when the file holds none
     * @throws BadGatewayException when its times make no sense
     */
    public Optional<StalwartCalendarEvent> readInvitation(String accessToken, String accountId, String blobId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, INVITATION_READING, blobId, accountId);
        // The server knows the format of a calendar file
        StalwartMethodCall parseFile = new StalwartMethodCall(METHOD_CALENDAR_EVENT_PARSE, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_BLOB_IDS, List.of(blobId),
                FIELD_PROPERTIES, EVENT_PROPERTIES), CALL_EVENTS);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(parseFile));
        // The meeting itself, when the file holds one
        JsonNode parsed = selectFirstEvent(answers.find(CALL_EVENTS), blobId);
        // The event with its instants, which the server leaves out for a file
        Optional<StalwartCalendarEvent> event = readParsedEvent(blobId, parsed);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, INVITATION_READ, blobId, event.isPresent());
        return event;
    }

    /**
     * Finds the event of an invitation in the user's calendar.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the calendar's account
     * @param uid         the id every participant's calendar knows it by
     * @return the event, or empty while the calendar does not have it
     */
    public Optional<StalwartCalendarEvent> findEvent(String accessToken, String accountId, String uid) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENT_FINDING, accountId);
        // Every calendar knows the event by the same id
        StalwartMethodCall findByUid = new StalwartMethodCall(METHOD_CALENDAR_EVENT_QUERY, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_FILTER, Map.of(FIELD_UID, uid)), CALL_FOUND);
        // What it reads of it, in the same request
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(findByUid, buildReadFound(accountId)));
        // The event, when the calendar has it
        Optional<StalwartCalendarEvent> event = selectFirst(readEvents(answers.find(CALL_EVENTS)));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENT_FOUND, accountId, event.isPresent());
        return event;
    }

    private String formatWithoutZone(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).withNano(0).format(
                DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    private StalwartMethodCall buildReadFound(String accountId) {
        return new StalwartMethodCall(METHOD_CALENDAR_EVENT_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, CALL_FOUND, FIELD_NAME, METHOD_CALENDAR_EVENT_QUERY,
                        FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, EVENT_PROPERTIES), CALL_EVENTS);
    }

    private List<StalwartCalendarEvent> readEvents(JsonNode answer) {
        List<StalwartCalendarEvent> events = new ArrayList<>();
        // In the order of the server
        for (JsonNode event : answer.path(FIELD_LIST)) {
            events.add(answerReader.read(event, StalwartCalendarEvent.class));
        }
        return events;
    }

    private Optional<StalwartCalendarEvent> selectFirst(List<StalwartCalendarEvent> events) {
        // The user has not answered yet, or deleted it
        if (events.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(events.getFirst());
    }

    private JsonNode selectFirstEvent(JsonNode answer, String blobId) {
        JsonNode parsed = answer.path(FIELD_PARSED).path(blobId);
        // A file can hold several events; an invitation's first one is the meeting itself
        if (parsed.isArray()) {
            return parsed.path(0);
        }
        return parsed;
    }

    private Optional<StalwartCalendarEvent> readParsedEvent(String blobId, JsonNode parsed) {
        // The server could not read the file, or it holds something else
        if (!(parsed instanceof ObjectNode event)) {
            return Optional.empty();
        }
        // The sender wrote the times, so they can be anything
        try {
            String zone = event.path(FIELD_TIME_ZONE).asString("");
            // Without a time zone, the server's own calendar counts in UTC as well
            if (zone.isEmpty()) {
                zone = ZoneOffset.UTC.getId();
            }
            ZonedDateTime start = LocalDateTime.parse(event.path(FIELD_START).asString("")).atZone(ZoneId.of(zone));
            StalwartDuration duration = StalwartDuration.parse(event.path(FIELD_DURATION).asString(""));
            event.put(FIELD_UTC_START, start.toInstant().toString());
            event.put(FIELD_UTC_END, start.plus(duration.days()).plus(duration.time()).toInstant().toString());
        } catch (DateTimeException | ArithmeticException exception) {
            // The class only, and no cause: the message quotes the invitation
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, INVITATION_UNREADABLE, blobId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return Optional.of(answerReader.read(event, StalwartCalendarEvent.class));
    }
}
