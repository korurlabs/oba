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
import java.util.HashMap;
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

    private static final String ACCOUNT_ID = "accountId";
    private static final String PROPERTIES = "properties";
    private static final String UTC_START = "utcStart";
    private static final String UTC_END = "utcEnd";
    private static final String FOUND = "found";
    private static final String EVENTS = "events";
    private static final String NEW_EVENT = "event";
    // The most files the server reads in one call
    private static final int PARSE_LIMIT = 10;
    private static final List<String> EVENT_PROPERTIES = List.of("id", "uid", "title", "description", "method",
            UTC_START, UTC_END, "start", "duration", "timeZone", "showWithoutTime", "status", "freeBusyStatus",
            "locations", "virtualLocations", "participants");
    // What the server itself sets on an event, which a new one must not bring.
    private static final List<String> SERVER_SET_PROPERTIES = List.of("id", "baseEventId", "isDraft", "isOrigin",
            UTC_START, UTC_END, "calendarIds", "method", "created", "updated");

    private final StalwartJmapClient jmapClient;
    private final ObjectMapper objectMapper;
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
        this.objectMapper = objectMapper;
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
        StalwartMethodCall find = new StalwartMethodCall("CalendarEvent/query", Map.of(ACCOUNT_ID, accountId,
                "filter", Map.of("after", toLocal(from), "before", toLocal(until)),
                "sort", List.of(Map.of("property", "start", "isAscending", true)),
                "expandRecurrences", true, "limit", limit), FOUND);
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
     * Tells which events a number of calendar files invite to.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param blobIds     the calendar files of its mails
     * @return the uid of the event by file; a file that is no invitation or cannot be read is left out
     */
    public Map<String, String> readInvitedEvents(String accessToken, String accountId, List<String> blobIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, INVITATIONS_READING, blobIds.size(), accountId);
        Map<String, String> uids = new HashMap<>();
        for (int start = 0; start < blobIds.size(); start += PARSE_LIMIT) {
            List<String> some = blobIds.subList(start, Math.min(start + PARSE_LIMIT, blobIds.size()));
            JsonNode parsed = call(accessToken, "CalendarEvent/parse", Map.of(ACCOUNT_ID, accountId, "blobIds", some,
                    PROPERTIES, List.of("uid", "method"))).path("parsed");
            for (String blobId : some) {
                JsonNode event = selectMeeting(parsed.path(blobId));
                String uid = event.path("uid").asString("");
                if (!uid.isEmpty() && "request".equalsIgnoreCase(event.path("method").asString(""))) {
                    uids.put(blobId, uid);
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, INVITATIONS_READ, uids.size(), accountId);
        return uids;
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
                "CalendarEvent/query", Map.of(ACCOUNT_ID, accountId, "filter", Map.of("uid", uid)), FOUND));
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
        event.putObject("calendarIds").put(findDefaultCalendarId(accessToken, accountId), true);
        JsonNode answer = call(accessToken, "CalendarEvent/set", Map.of(ACCOUNT_ID, accountId,
                "sendSchedulingMessages", false, "create", Map.of(NEW_EVENT, event)));
        String eventId = answer.path("created").path(NEW_EVENT).path("id").asString("");
        ensureAccepted(accountId, !eventId.isEmpty(), answer.path("notCreated").path(NEW_EVENT));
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
        JsonNode answer = call(accessToken, "CalendarEvent/set", Map.of(ACCOUNT_ID, accountId,
                "sendSchedulingMessages", true, "update", Map.of(eventId,
                        Map.of("participants/" + escape(participantId) + "/participationStatus", status))));
        boolean isFound = answer.path("updated").has(eventId);
        JsonNode refusal = answer.path("notUpdated").path(eventId);
        ensureAccepted(accountId, isFound || "notFound".equals(refusal.path("type").asString("")), refusal);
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
                List.of(new StalwartMethodCall(method, arguments, EVENTS))).find(EVENTS);
    }

    private List<StalwartCalendarEvent> findAndRead(String accessToken, String accountId, StalwartMethodCall find) {
        StalwartMethodCall read = new StalwartMethodCall("CalendarEvent/get", Map.of(ACCOUNT_ID, accountId,
                "#ids", Map.of("resultOf", FOUND, "name", "CalendarEvent/query", "path", "/ids"),
                PROPERTIES, EVENT_PROPERTIES), EVENTS);
        List<StalwartCalendarEvent> events = new ArrayList<>();
        for (JsonNode event : jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS, List.of(find, read))
                .find(EVENTS).path("list")) {
            events.add(toEvent(event));
        }
        return events;
    }

    private JsonNode parse(String accessToken, String accountId, String blobId, List<String> properties) {
        Map<String, Object> arguments = Map.of(ACCOUNT_ID, accountId, "blobIds", List.of(blobId));
        if (properties != null) {
            arguments = Map.of(ACCOUNT_ID, accountId, "blobIds", List.of(blobId), PROPERTIES, properties);
        }
        return selectMeeting(call(accessToken, "CalendarEvent/parse", arguments).path("parsed").path(blobId));
    }

    // A file can hold several events; an invitation's first one is the meeting itself
    private JsonNode selectMeeting(JsonNode parsed) {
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
        } catch (DateTimeException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, INVITATION_UNREADABLE, blobId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return Optional.of(toEvent(event));
    }

    // A sender decides what an invitation holds, so one that cannot be read is an upstream failure, not a bug of Oba.
    private StalwartCalendarEvent toEvent(JsonNode event) {
        try {
            return objectMapper.treeToValue(event, StalwartCalendarEvent.class);
        } catch (JacksonException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, EVENT_UNREADABLE, event.path("id").asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }

    // The server gives the instants of an event in a calendar, but not of one in a file.
    private void setInstants(ObjectNode event) {
        String zone = event.path("timeZone").asString("");
        if (zone.isEmpty()) {
            // Without a time zone, the server's own calendar counts in UTC as well
            zone = ZoneOffset.UTC.getId();
        }
        ZonedDateTime start = LocalDateTime.parse(event.path("start").asString("")).atZone(ZoneId.of(zone));
        StalwartDuration duration = StalwartDuration.parse(event.path("duration").asString(""));
        event.put(UTC_START, start.toInstant().toString());
        event.put(UTC_END, start.plus(duration.days()).plus(duration.time()).toInstant().toString());
    }

    private ObjectNode toNewEvent(JsonNode parsed) {
        if (!(parsed instanceof ObjectNode event)) {
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        event.remove(SERVER_SET_PROPERTIES);
        return event;
    }

    private String findDefaultCalendarId(String accessToken, String accountId) {
        JsonNode calendars = call(accessToken, "Calendar/get", Map.of(ACCOUNT_ID, accountId,
                PROPERTIES, List.of("id", "isDefault"))).path("list");
        for (JsonNode calendar : calendars) {
            if (calendar.path("isDefault").asBoolean(false)) {
                return calendar.path("id").asString("");
            }
        }
        return calendars.path(0).path("id").asString("");
    }

    private void ensureAccepted(String accountId, boolean isAccepted, JsonNode refusal) {
        if (!isAccepted) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    refusal.path("type").asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
