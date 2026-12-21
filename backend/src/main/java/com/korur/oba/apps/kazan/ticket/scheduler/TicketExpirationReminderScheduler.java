package com.korur.oba.apps.kazan.ticket.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

import static com.korur.oba.apps.kazan.ticket.constant.scheduler.TicketExpirationReminderSchedulerLogConstant.*;

/**
 * Purpose:
 * Emails, once a day, the people of each open expiration ticket that has reached a reminder step, through
 * {@link TicketExpirationService#remindTicket}, one ticket per transaction.
 *
 * Bigger picture:
 * A ticket whose reminders failed is logged as an error and looked at again by the next daily run; the other
 * tickets are reminded regardless. Every instance runs the job: the reminder record per person, step and expiry,
 * written with the email, keeps two instances from emailing twice.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class TicketExpirationReminderScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketExpirationReminderScheduler.class);

    private final TicketExpirationService ticketExpirationService;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Sends the reminders due today.
     *
     * Bigger picture:
     * Each ticket runs in its own transaction, so a ticket that fails holds back none of the others.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    @Scheduled(cron = TicketExpirationConstant.RUN_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void remindDueTickets() {
        // One request id for the whole run, so its log lines can be read together as one job.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // One moment for the whole run, so every ticket is measured against the same day.
            Instant now = clock.instant();
            // The open expiration tickets inside a reminder window; none when they cannot be read, which is logged.
            List<UUID> ticketsDueForReminder = findTicketsDueForReminder(now);
            // Remind each ticket on its own, so one failure holds back none of the others, and log how it went.
            remindEachDueTicket(ticketsDueForReminder, now);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this run's request id.
            LoggingMdc.clearManagedContext();
        }
    }

    private List<UUID> findTicketsDueForReminder(Instant now) {
        try {
            return ticketExpirationService.findTicketIdsDueForReminder(now);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the next daily run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, TICKETS_NOT_READ, e, now);
            return List.of();
        }
    }

    private void remindEachDueTicket(List<UUID> ticketsDueForReminder, Instant now) {
        int emailsQueued = 0;
        int failed = 0;
        // Each ticket is reminded in its own transaction; its emails count towards the run summary.
        for (UUID ticketId : ticketsDueForReminder) {
            try {
                emailsQueued += ticketExpirationService.remindTicket(ticketId, now);
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other tickets must still be reminded, and the next daily run
                // looks at this ticket again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, TICKET_FAILED, e, ticketId);
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, RUN_COMPLETED, ticketsDueForReminder.size(),
                emailsQueued, failed);
    }
}
