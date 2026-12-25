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
import java.util.HashMap;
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
import com.korur.oba.dojo.exception.internal.business.ValidationException;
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

    // What Oba shows of an event
    private static final List<String> EVENT_PROPERTIES = List.of(FIELD_ID, FIELD_UID, FIELD_TITLE, FIELD_DESCRIPTION,
            FIELD_METHOD, FIELD_UTC_START, FIELD_UTC_END, FIELD_START, FIELD_DURATION, FIELD_TIME_ZONE,
            FIELD_SHOW_WITHOUT_TIME, FIELD_STATUS, FIELD_FREE_BUSY_STATUS, FIELD_LOCATIONS, FIELD_VIRTUAL_LOCATIONS,
            FIELD_PARTICIPANTS);
    // What the server itself sets on an event, which a new one must not bring
    private static final List<String> SERVER_SET_PROPERTIES = List.of(FIELD_ID, FIELD_BASE_EVENT_ID, FIELD_IS_DRAFT,
            FIELD_IS_ORIGIN, FIELD_UTC_START, FIELD_UTC_END, FIELD_CALENDAR_IDS, FIELD_METHOD, FIELD_CREATED,
            FIELD_UPDATED);

    // The most files the server reads in one call
    private static final int PARSE_LIMIT = 10;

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
     * Tells which events a number of calendar files invite to.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param blobIds     the calendar files of its mails, at least one
     * @return the uid of the event by file; a file that is no invitation or cannot be read is left out
     */
    public Map<String, String> readInvitedEvents(String accessToken, String accountId, List<String> blobIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, INVITATIONS_READING, blobIds.size(), accountId);
        // The server reads a few files in each call
        List<StalwartMethodCall> parseFiles = buildParseCalls(accountId, blobIds);
        // All of them in one request
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS, parseFiles);
        // Only the files that invite somebody
        Map<String, String> uids = selectInvitedUids(parseFiles, answers);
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

    /**
     * Puts the event of an invitation in the user's calendar, still unanswered, and tells nobody.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the calendar's account
     * @param blobId      the calendar file of the mail
     * @return the event's id
     * @throws ValidationException VAL_MAILBOX_FULL when the mailbox has no room
     * @throws BadGatewayException when the server refuses it for another reason
     */
    public String addInvitation(String accessToken, String accountId, String blobId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, EVENT_ADDING, blobId, accountId);
        // The whole event as the server reads it, not only the fields Oba knows
        StalwartMethodCall parseFile = new StalwartMethodCall(METHOD_CALENDAR_EVENT_PARSE, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_BLOB_IDS, List.of(blobId)), CALL_EVENTS);
        // The calendars it can go into, of which one is the default
        StalwartMethodCall readCalendars = new StalwartMethodCall(METHOD_CALENDAR_GET, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_PROPERTIES, List.of(FIELD_ID, FIELD_IS_DEFAULT)), CALL_CALENDARS);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(parseFile, readCalendars));
        // Where a new event goes
        String calendarId = selectDefaultCalendarId(answers.find(CALL_CALENDARS));
        // The event as a new one of that calendar
        ObjectNode event = buildNewEvent(blobId, selectFirstEvent(answers.find(CALL_EVENTS), blobId), calendarId);
        // Nobody is told, because the user has not answered yet
        StalwartMethodCall create = new StalwartMethodCall(METHOD_CALENDAR_EVENT_SET, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_SEND_SCHEDULING_MESSAGES, false,
                FIELD_CREATE, Map.of(CALL_EVENT, event)), CALL_EVENTS);
        // The id the server gave it
        String eventId = readCreatedId(accountId, jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(create)).find(CALL_EVENTS));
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
        // Only the user's own answer changes, whatever else the organizer changes meanwhile
        String statusPath = FIELD_PREFIX_PARTICIPANTS + escape(participantId) + FIELD_SUFFIX_PARTICIPATION_STATUS;
        // The server tells the organizer
        StalwartMethodCall update = new StalwartMethodCall(METHOD_CALENDAR_EVENT_SET, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_SEND_SCHEDULING_MESSAGES, true,
                FIELD_UPDATE, Map.of(eventId, Map.of(statusPath, status))), CALL_EVENTS);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_CALENDARS,
                List.of(update));
        // The user can have deleted the event meanwhile
        boolean isFound = readIsUpdated(accountId, eventId, answers.find(CALL_EVENTS));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ANSWERED, eventId, isFound);
        return isFound;
    }

    private String formatWithoutZone(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).withNano(0).format(
                DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    private String escape(String name) {
        // A slash or a tilde in a name means something else in a JMAP patch
        return name.replace("~", "~0").replace("/", "~1");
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

    private List<StalwartMethodCall> buildParseCalls(String accountId, List<String> blobIds) {
        List<StalwartMethodCall> parseFiles = new ArrayList<>();
        // The number of the first file tells the calls apart
        for (int start = 0; start < blobIds.size(); start += PARSE_LIMIT) {
            List<String> some = blobIds.subList(start, Math.min(start + PARSE_LIMIT, blobIds.size()));
            parseFiles.add(new StalwartMethodCall(METHOD_CALENDAR_EVENT_PARSE, Map.of(FIELD_ACCOUNT_ID, accountId,
                    FIELD_BLOB_IDS, some, FIELD_PROPERTIES, List.of(FIELD_UID, FIELD_METHOD)), CALL_EVENTS + start));
        }
        return parseFiles;
    }

    private Map<String, String> selectInvitedUids(List<StalwartMethodCall> parseFiles, StalwartMethodAnswers answers) {
        Map<String, String> uids = new HashMap<>();
        // The files the server could read, call by call
        for (StalwartMethodCall parseFile : parseFiles) {
            for (Map.Entry<String, JsonNode> file : answers.find(parseFile.callId()).path(FIELD_PARSED).properties()) {
                JsonNode event = file.getValue();
                // A file can hold several events; an invitation's first one is the meeting itself
                if (event.isArray()) {
                    event = event.path(0);
                }
                String uid = event.path(FIELD_UID).asString("");
                // The answer of a guest is a calendar file as well
                if (!uid.isEmpty() && VALUE_REQUEST.equalsIgnoreCase(event.path(FIELD_METHOD).asString(""))) {
                    uids.put(file.getKey(), uid);
                }
            }
        }
        return uids;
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

    private String selectDefaultCalendarId(JsonNode answer) {
        JsonNode calendars = answer.path(FIELD_LIST);
        // The user can have several
        for (JsonNode calendar : calendars) {
            // Where the user's other programs put new events as well
            if (calendar.path(FIELD_IS_DEFAULT).asBoolean(false)) {
                return calendar.path(FIELD_ID).asString("");
            }
        }
        return calendars.path(0).path(FIELD_ID).asString("");
    }

    private ObjectNode buildNewEvent(String blobId, JsonNode parsed, String calendarId) {
        // The file was read before, so it can only be gone or changed
        if (!(parsed instanceof ObjectNode event)) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, INVITATION_MISSING, blobId);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        event.remove(SERVER_SET_PROPERTIES);
        event.putObject(FIELD_CALENDAR_IDS).put(calendarId, true);
        return event;
    }

    private String readCreatedId(String accountId, JsonNode answer) {
        String eventId = answer.path(FIELD_CREATED).path(CALL_EVENT).path(FIELD_ID).asString("");
        String refusal = answer.path(FIELD_NOT_CREATED).path(CALL_EVENT).path(FIELD_TYPE).asString("");
        // Trying again does not help in a full mailbox, so the user is told what does
        if (VALUE_OVER_QUOTA.equals(refusal)) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, refusal);
            throw new ValidationException(ExceptionDomainStalwartError.VAL_MAILBOX_FULL);
        }
        // Without an id there is no event to answer
        if (eventId.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, refusal);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return eventId;
    }

    private boolean readIsUpdated(String accountId, String eventId, JsonNode answer) {
        // The server names every event it changed
        if (answer.path(FIELD_UPDATED).has(eventId)) {
            return true;
        }
        String refusal = answer.path(FIELD_NOT_UPDATED).path(eventId).path(FIELD_TYPE).asString("");
        // The user must not believe the organizer knows the answer when it was refused
        if (!VALUE_NOT_FOUND.equals(refusal)) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, refusal);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return false;
    }
}
