package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxCalendarServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.helper.MailInvitationHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxEventMapper;
import com.korur.oba.apps.mail.service.MailboxCalendarQueryService;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Reads the calendar from the mail server, which keeps it; Oba stores nothing of it.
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
    private final MailInvitationHelper mailInvitationHelper;
    private final MailboxEventMapper mailboxEventMapper;
    private final StalwartCalendarClient stalwartCalendarClient;
    private final LoggingService loggingService;

    @Override
    public List<MailboxEventResponse> listEvents(LocalDate week) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxCalendarServiceLogConstant.EVENTS_LISTING, week);
        // The calendar is the user's own, like their mailbox
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The week and a day on both sides
        Instant from = week.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant until = week.plusDays(8).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<StalwartCalendarEvent> found = stalwartCalendarClient.listEvents(mailboxes.accessToken(),
                mailboxes.ownAccountId(), from, until, MailboxConstant.EVENT_LIMIT);
        // Those that take place, as far as the user is concerned
        List<MailboxEventResponse> events = toResponses(found, mailboxes.ownAddress());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxCalendarServiceLogConstant.EVENTS_LISTED,
                events.size(), week);
        return events;
    }

    private List<MailboxEventResponse> toResponses(List<StalwartCalendarEvent> found, String ownAddress) {
        List<MailboxEventResponse> events = new ArrayList<>();
        for (StalwartCalendarEvent event : found) {
            Optional<Map.Entry<String, StalwartParticipant>> user = mailInvitationHelper.findParticipant(event,
                    ownAddress);
            boolean isDeclined = user.isPresent()
                    && MailboxConstant.EVENT_DECLINED.equals(user.get().getValue().participationStatus());
            boolean isTakingPlace = event.utcStart() != null && event.utcEnd() != null
                    && !MailboxConstant.EVENT_CANCELLED.equals(event.status());
            if (isTakingPlace && !isDeclined) {
                events.add(mailboxEventMapper.toResponse(event, ownAddress));
            }
        }
        return events;
    }
}
