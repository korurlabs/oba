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
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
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
 * Reads the ticket through the ticket query service and writes the evidence and the next drill ticket through
 * the compliance evidence and ticket services, inside the transaction of the move to DONE. The completion day
 * is today in UTC, from the application clock, so the due date and the validity are calendar days that read the
 * same for every viewer.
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

    // Tells whether the ticket already proves its controls.
    private final ComplianceEvidenceQueryService complianceEvidenceQueryService;

    // Records the evidence the finished drill proves.
    private final ComplianceEvidenceService complianceEvidenceService;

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
        // The ticket that reached DONE, with its drill details, controls and people.
        Ticket ticket = ticketQueryService.getEntityById(ticketId);
        // The drill is finished today, counted as a calendar day in UTC.
        LocalDate completionDay = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        // A recurring drill is due again the interval after today; a one-off drill, or another ticket, never.
        LocalDate nextDueDay = selectNextDueDay(ticket.getDrill(), completionDay);
        // A drill ticket proves its controls once: not without controls, and not when evidence already cites it.
        boolean evidenceIsDue = isEvidenceDue(organizationId, ticket);
        // Record the evidence on the drill's controls, collected by whoever finished it, valid until the next drill.
        recordEvidenceWhenDue(evidenceIsDue, organizationId, ticket, actorId, completionDay, nextDueDay);
        // A recurring drill opens one next ticket, unless a live one already follows this ticket.
        boolean nextTicketIsDue = isNextTicketDue(ticket, nextDueDay);
        // Open the next drill ticket, due at the start of the next due day in UTC.
        openNextTicketWhenDue(nextTicketIsDue, organizationId, ticketId, nextDueDay);
        // Record what the completion wrote, to explain a drill that lacks its evidence or its next ticket.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.DRILL_TICKET_COMPLETED,
                ticketId, organizationId, ticket.getDrill() != null, evidenceIsDue, nextTicketIsDue, nextDueDay);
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
     * Whether the finished ticket records evidence: it is a drill ticket, it proves at least one control, and no
     * live TICKET evidence cites it yet.
     */
    private boolean isEvidenceDue(UUID organizationId, Ticket ticket) {
        // Another ticket, or a drill that proves no control, has nothing to record; the lookup is skipped.
        if (ticket.getDrill() == null || ticket.getControls().isEmpty()) {
            return false;
        }
        // A ticket reopened and closed again, or one an admin already cited, keeps its one evidence item.
        return !complianceEvidenceQueryService.existsTicketEvidence(organizationId, ticket.getId());
    }

    /**
     * Records the TICKET evidence of the finished drill ticket on its controls, when it is due.
     */
    private void recordEvidenceWhenDue(boolean evidenceIsDue, UUID organizationId, Ticket ticket, UUID actorId,
                                       LocalDate completionDay, LocalDate nextDueDay) {
        // A ticket that records nothing is left alone.
        if (!evidenceIsDue) {
            return;
        }
        // The title names the ticket, cut to the evidence title limit, so the register shows which drill proved it.
        String title = String.format(Locale.ROOT, TicketConstant.DRILL_EVIDENCE_TITLE_FORMAT, ticket.getKey(),
                ticket.getTitle());
        if (title.length() > ComplianceEvidenceConstant.TITLE_MAX_LENGTH) {
            title = title.substring(0, ComplianceEvidenceConstant.TITLE_MAX_LENGTH);
        }
        Set<UUID> provenControls = new HashSet<>();
        // The evidence proves every control the drill names.
        for (ComplianceControl control : ticket.getControls()) {
            provenControls.add(control.getId());
        }
        complianceEvidenceService.createDrillEvidence(organizationId, ticket.getId(), actorId, title, completionDay,
                nextDueDay, provenControls);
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
