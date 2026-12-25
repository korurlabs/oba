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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxCalendarServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.helper.MailInvitationMailHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxEventMapper;
import com.korur.oba.apps.mail.service.MailboxCalendarQueryService;
import com.korur.oba.apps.mail.util.MailEventUtil;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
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
    private final MailInvitationMailHelper mailInvitationMailHelper;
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
        // The end is not part of it
        Instant until = week.plusDays(8).atStartOfDay(ZoneOffset.UTC).toInstant();
        // Each repeat of an event is one of its own
        List<StalwartCalendarEvent> found = stalwartCalendarClient.listEvents(mailboxes.accessToken(),
                mailboxes.ownAccountId(), from, until, MailboxConstant.EVENT_LIMIT);
        // Those that take place, as far as the user is concerned
        List<StalwartCalendarEvent> shown = selectShown(found, mailboxes.ownAddress());
        // The mails the user answers the invitations in
        Map<String, String> mailsByEvent = findMails(mailboxes, shown);
        // As the web app shows them
        List<MailboxEventResponse> events = buildEvents(shown, mailboxes.ownAddress(), mailsByEvent);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxCalendarServiceLogConstant.EVENTS_LISTED,
                events.size(), week);
        return events;
    }

    private List<StalwartCalendarEvent> selectShown(List<StalwartCalendarEvent> found, String ownAddress) {
        List<StalwartCalendarEvent> shown = new ArrayList<>();
        // In the order the server gave them, which is that of their start
        for (StalwartCalendarEvent event : found) {
            // One the user declined or the organizer called off stays in the calendar of the server
            if (MailEventUtil.isAttended(event, ownAddress)) {
                shown.add(event);
            }
        }
        return shown;
    }

    private Map<String, String> findMails(OpenMailboxes mailboxes, List<StalwartCalendarEvent> shown) {
        List<StalwartCalendarEvent> invited = new ArrayList<>();
        // The user's own events came with no mail
        for (StalwartCalendarEvent event : shown) {
            if (MailEventUtil.findParticipant(event, mailboxes.ownAddress()).isPresent()) {
                invited.add(event);
            }
        }
        try {
            return mailInvitationMailHelper.findMails(mailboxes, invited);
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: the week is worth showing without the way to the mails
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.INVITATION_MAILS_UNREAD,
                    exception.getClass().getSimpleName());
            return new HashMap<>();
        }
    }

    private List<MailboxEventResponse> buildEvents(List<StalwartCalendarEvent> shown, String ownAddress,
                                                   Map<String, String> mailsByEvent) {
        List<MailboxEventResponse> events = new ArrayList<>();
        // An event whose mail is gone is shown without it
        for (StalwartCalendarEvent event : shown) {
            events.add(mailboxEventMapper.toResponse(event, ownAddress, mailsByEvent.get(event.uid())));
        }
        return events;
    }
}
