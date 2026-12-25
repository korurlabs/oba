package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.core.JacksonException;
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
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
import static com.korur.oba.connect.stalwart.constant.client.StalwartCalendarClientLogConstant.*;

/**
 * Reads the calendar on the Stalwart server and answers invitations, with the signed-in user's own token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartCalendarClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartCalendarClient.class);

    private static final List<String> EVENT_PROPERTIES = List.of(FIELD_ID, FIELD_UID, FIELD_TITLE, FIELD_DESCRIPTION, FIELD_METHOD,
            FIELD_UTC_START, FIELD_UTC_END, FIELD_START, FIELD_DURATION, FIELD_TIME_ZONE, FIELD_SHOW_WITHOUT_TIME, FIELD_STATUS, FIELD_FREE_BUSY_STATUS,
            FIELD_LOCATIONS, FIELD_VIRTUAL_LOCATIONS, FIELD_PARTICIPANTS);
    // What the server itself sets on an event, which a new one must not bring.
    private static final List<String> SERVER_SET_PROPERTIES = List.of(FIELD_ID, FIELD_BASE_EVENT_ID, FIELD_IS_DRAFT, FIELD_IS_ORIGIN,
            FIELD_UTC_START, FIELD_UTC_END, FIELD_CALENDAR_IDS, FIELD_METHOD, FIELD_CREATED, FIELD_UPDATED);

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
     */
    public List<StalwartCalendarEvent> listEvents(String accessToken, String accountId, Instant from, Instant until,
                                                  int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENTS_LISTING, accountId, from, until);
        // The filter takes local times, which are in UTC when no time zone is named
        StalwartMethodCall find = new StalwartMethodCall(METHOD_CALENDAR_EVENT_QUERY, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_FILTER, Map.of(FIELD_AFTER, toLocal(from), FIELD_BEFORE, toLocal(until)),
                FIELD_SORT, List.of(Map.of(FIELD_PROPERTY, FIELD_START, FIELD_IS_ASCENDING, true)),
                FIELD_EXPAND_RECURRENCES, true, FIELD_LIMIT, limit), CALL_FOUND);
        List<StalwartCalendarEvent> events = findAndRead(accessToken, accountId, find);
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
        JsonNode parsed = parse(accessToken, accountId, blobId, EVENT_PROPERTIES);
        Optional<StalwartCalendarEvent> event = readEvent(blobId, parsed);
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
        List<StalwartCalendarEvent> events = findAndRead(accessToken, accountId, new StalwartMethodCall(
                METHOD_CALENDAR_EVENT_QUERY, Map.of(FIELD_ACCOUNT_ID, accountId, FIELD_FILTER, Map.of(FIELD_UID, uid)), CALL_FOUND));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENT_FOUND, accountId, !events.isEmpty());
        if (events.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(events.getFirst());
    }

    /**
     * Puts the event of an invitation in the user's calendar, still unanswered, and tells nobody.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the calendar's account
     * @param blobId      the calendar file of the mail
     * @return the event's id
     * @throws BadGatewayException when the server refuses it
     */
    public String addInvitation(String accessToken, String accountId, String blobId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENT_ADDING, blobId, accountId);
        // The whole event as the server reads it, not only the fields Oba knows
        ObjectNode event = toNewEvent(parse(accessToken, accountId, blobId, null));
        event.putObject(FIELD_CALENDAR_IDS).put(findDefaultCalendarId(accessToken, accountId), true);
        JsonNode answer = call(accessToken, METHOD_CALENDAR_EVENT_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_SEND_SCHEDULING_MESSAGES, false, FIELD_CREATE, Map.of(CALL_EVENT, event)));
        String eventId = answer.path(FIELD_CREATED).path(CALL_EVENT).path(FIELD_ID).asString("");
        ensureAccepted(accountId, !eventId.isEmpty(), answer.path(FIELD_NOT_CREATED).path(CALL_EVENT));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENT_ADDED, eventId, accountId);
        return eventId;
    }

    /**
     * Sets how the user answers an event. The server tells the organizer.
     *
     * @param accessToken   the signed-in user's own access token
     * @param accountId     the calendar's account
     * @param eventId       the event
     * @param participantId the event's own id of the user
     * @param status        accepted, declined or needs-action
     * @return whether the calendar still has the event
     * @throws BadGatewayException when the server refuses it
     */
    public boolean answerEvent(String accessToken, String accountId, String eventId, String participantId,
                               String status) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ANSWERING, eventId, status);
        JsonNode answer = call(accessToken, METHOD_CALENDAR_EVENT_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_SEND_SCHEDULING_MESSAGES, true, FIELD_UPDATE, Map.of(eventId,
                        Map.of(FIELD_PREFIX_PARTICIPANTS + escape(participantId) + FIELD_SUFFIX_PARTICIPATION_STATUS, status))));
        boolean isFound = answer.path(FIELD_UPDATED).has(eventId);
        JsonNode refusal = answer.path(FIELD_NOT_UPDATED).path(eventId);
        ensureAccepted(accountId, isFound || VALUE_NOT_FOUND.equals(refusal.path(FIELD_TYPE).asString("")), refusal);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ANSWERED, eventId, isFound);
        return isFound;
    }

    private String toLocal(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).withNano(0).format(
                DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    // A slash or a tilde in a name means something else in a JMAP patch.
    private String escape(String name) {
        return name.replace("~", "~0").replace("/", "~1");
    }

    private JsonNode call(String accessToken, String method, Map<String, Object> arguments) {
        return jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(new StalwartMethodCall(method, arguments, CALL_EVENTS))).find(CALL_EVENTS);
    }

    private List<StalwartCalendarEvent> findAndRead(String accessToken, String accountId, StalwartMethodCall find) {
        StalwartMethodCall read = new StalwartMethodCall(METHOD_CALENDAR_EVENT_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, CALL_FOUND, FIELD_NAME, METHOD_CALENDAR_EVENT_QUERY, FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, EVENT_PROPERTIES), CALL_EVENTS);
        List<StalwartCalendarEvent> events = new ArrayList<>();
        for (JsonNode event : jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS, List.of(find, read))
                .find(CALL_EVENTS).path(FIELD_LIST)) {
            events.add(answerReader.read(event, StalwartCalendarEvent.class));
        }
        return events;
    }

    private JsonNode parse(String accessToken, String accountId, String blobId, List<String> properties) {
        Map<String, Object> arguments = Map.of(FIELD_ACCOUNT_ID, accountId, FIELD_BLOB_IDS, List.of(blobId));
        if (properties != null) {
            arguments = Map.of(FIELD_ACCOUNT_ID, accountId, FIELD_BLOB_IDS, List.of(blobId), FIELD_PROPERTIES, properties);
        }
        JsonNode parsed = call(accessToken, METHOD_CALENDAR_EVENT_PARSE, arguments).path(FIELD_PARSED).path(blobId);
        // A file can hold several events; an invitation's first one is the meeting itself
        if (parsed.isArray()) {
            return parsed.path(0);
        }
        return parsed;
    }

    private Optional<StalwartCalendarEvent> readEvent(String blobId, JsonNode parsed) {
        if (!(parsed instanceof ObjectNode event)) {
            return Optional.empty();
        }
        try {
            setInstants(event);
            return Optional.of(answerReader.read(event, StalwartCalendarEvent.class));
        } catch (DateTimeException | JacksonException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, INVITATION_UNREADABLE, blobId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }

    // The server gives the instants of an event in a calendar, but not of one in a file.
    private void setInstants(ObjectNode event) {
        String zone = event.path(FIELD_TIME_ZONE).asString("");
        if (zone.isEmpty()) {
            // Without a time zone, the server's own calendar counts in UTC as well
            zone = ZoneOffset.UTC.getId();
        }
        ZonedDateTime start = LocalDateTime.parse(event.path(FIELD_START).asString("")).atZone(ZoneId.of(zone));
        StalwartDuration duration = StalwartDuration.parse(event.path(FIELD_DURATION).asString(""));
        event.put(FIELD_UTC_START, start.toInstant().toString());
        event.put(FIELD_UTC_END, start.plus(duration.days()).plus(duration.time()).toInstant().toString());
    }

    private ObjectNode toNewEvent(JsonNode parsed) {
        if (!(parsed instanceof ObjectNode event)) {
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        event.remove(SERVER_SET_PROPERTIES);
        return event;
    }

    private String findDefaultCalendarId(String accessToken, String accountId) {
        JsonNode calendars = call(accessToken, METHOD_CALENDAR_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_PROPERTIES, List.of(FIELD_ID, FIELD_IS_DEFAULT))).path(FIELD_LIST);
        for (JsonNode calendar : calendars) {
            if (calendar.path(FIELD_IS_DEFAULT).asBoolean(false)) {
                return calendar.path(FIELD_ID).asString("");
            }
        }
        return calendars.path(0).path(FIELD_ID).asString("");
    }

    private void ensureAccepted(String accountId, boolean isAccepted, JsonNode refusal) {
        if (!isAccepted) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    refusal.path(FIELD_TYPE).asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
