package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.service.TicketDrillServiceLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.service.TicketDrillService;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link TicketDrillService}: the completion of a drill ticket that reached DONE.
 *
 * Bigger picture:
 * Reads the ticket through the ticket query service and opens the next drill ticket through the ticket service,
 * inside the transaction of the move to DONE. It records no compliance evidence: a person proves a drill with
 * evidence of type DRILL that cites the ticket. The completion day is today in UTC, from the application clock,
 * so the due date is a calendar day that reads the same for every viewer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class TicketDrillServiceImpl implements TicketDrillService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketDrillServiceImpl.class);

    // Reads the finished ticket and whether a next drill ticket already follows it.
    private final TicketQueryService ticketQueryService;

    // Opens the next drill ticket of a recurring drill.
    private final TicketService ticketService;

    // Gives the completion day, replaceable in tests.
    private final Clock clock;

    // Records each completion for the audit trail of the logs.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void completeDrillTicket(UUID organizationId, UUID ticketId, UUID actorId) {
        // Record which ticket reached DONE and who moved it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.DRILL_TICKET_COMPLETING,
                ticketId, organizationId, actorId);
        // The ticket that reached DONE, with its drill details and people.
        Ticket ticket = ticketQueryService.getEntityById(ticketId);
        // The drill is finished today, counted as a calendar day in UTC.
        LocalDate completionDay = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        // A recurring drill is due again the interval after today; a one-off drill, or another ticket, never.
        LocalDate nextDueDay = selectNextDueDay(ticket.getDrill(), completionDay);
        // A recurring drill opens one next ticket, unless a live one already follows this ticket.
        boolean nextTicketIsDue = isNextTicketDue(ticket, nextDueDay);
        // Open the next drill ticket, due at the start of the next due day in UTC.
        openNextTicketWhenDue(nextTicketIsDue, organizationId, ticketId, nextDueDay);
        // Record what the completion did, to explain a recurring drill that lacks its next ticket.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.DRILL_TICKET_COMPLETED,
                ticketId, organizationId, ticket.getDrill() != null, nextTicketIsDue, nextDueDay);
    }

    /**
     * The day the next drill of a recurring series is due: the completion day plus the interval; null for a
     * one-off drill and for a ticket that is no drill.
     */
    private static LocalDate selectNextDueDay(TicketDrill drill, LocalDate completionDay) {
        // Only a drill with an interval recurs.
        if (drill == null || drill.getIntervalMonths() == null) {
            return null;
        }
        return completionDay.plusMonths(drill.getIntervalMonths());
    }

    /**
     * Whether the finished ticket opens a next drill ticket: its drill recurs and no live ticket follows it yet.
     */
    private boolean isNextTicketDue(Ticket ticket, LocalDate nextDueDay) {
        // A one-off drill, or another ticket, has no next due day and opens nothing; the lookup is skipped.
        if (nextDueDay == null) {
            return false;
        }
        // One live successor per ticket, so a second DONE of the same ticket opens none.
        return !ticketQueryService.hasLiveDrillSuccessor(ticket.getId());
    }

    /**
     * Opens the next drill ticket, due at the start of the next due day in UTC, when it is due.
     */
    private void openNextTicketWhenDue(boolean nextTicketIsDue, UUID organizationId, UUID ticketId,
                                       LocalDate nextDueDay) {
        // A ticket that opens nothing is left alone.
        if (!nextTicketIsDue) {
            return;
        }
        ticketService.openNextDrillTicket(organizationId, ticketId, nextDueDay.atStartOfDay(ZoneOffset.UTC)
                .toInstant());
    }
}
