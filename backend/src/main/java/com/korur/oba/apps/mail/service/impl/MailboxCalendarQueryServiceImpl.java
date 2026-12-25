package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxCalendarServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.request.MailboxEventQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxEventMapper;
import com.korur.oba.apps.mail.service.MailboxCalendarQueryService;
import com.korur.oba.apps.mail.util.MailEventUtil;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Reads the calendar from the mail server, which keeps it; Oba stores nothing of it. No method opens a transaction,
 * because a slow mail server would then hold a database connection.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class MailboxCalendarQueryServiceImpl implements MailboxCalendarQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxCalendarQueryServiceImpl.class);

    private final MailboxAccessHelper mailboxAccessHelper;
    private final MailboxValidator mailboxValidator;
    private final MailboxEventMapper mailboxEventMapper;
    private final StalwartCalendarClient stalwartCalendarClient;
    private final LoggingService loggingService;

    @Override
    public List<MailboxEventResponse> listEvents(MailboxEventQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxCalendarServiceLogConstant.EVENTS_LISTING,
                request.getFrom(), request.getTo());
        // A calendar shows a week at most
        mailboxValidator.ensurePeriod(request.getFrom(), request.getTo());
        // The calendar is the user's own, like their mailbox
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The server counts whole days in UTC, so it is asked for a day more on both sides
        Instant from = request.getFrom().minus(1, ChronoUnit.DAYS);
        Instant until = request.getTo().plus(1, ChronoUnit.DAYS);
        // Each repeat of an event is one of its own
        List<StalwartCalendarEvent> found = stalwartCalendarClient.listEvents(mailboxes.accessToken(),
                mailboxes.ownAccountId(), from, until, MailboxConstant.EVENT_LIMIT);
        // Those that take place, as far as the user is concerned
        List<MailboxEventResponse> events = buildEvents(found, mailboxes.ownAddress(), request);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxCalendarServiceLogConstant.EVENTS_LISTED,
                events.size(), request.getFrom(), request.getTo());
        return events;
    }

    private List<MailboxEventResponse> buildEvents(List<StalwartCalendarEvent> found, String ownAddress,
                                                   MailboxEventQueryRequest request) {
        List<MailboxEventResponse> events = new ArrayList<>();
        // In the order the server gave them, which is that of their start
        for (StalwartCalendarEvent event : found) {
            // One the user declined or the organizer called off stays in the calendar of the server
            if (MailEventUtil.isAttended(event, ownAddress) && MailEventUtil.isWithin(event, request.getFrom(),
                    request.getTo(), request.getTimeZone())) {
                events.add(mailboxEventMapper.toResponse(event, ownAddress));
            }
        }
        return events;
    }
}
