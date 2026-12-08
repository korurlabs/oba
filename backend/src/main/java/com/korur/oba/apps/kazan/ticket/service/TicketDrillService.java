package com.korur.oba.apps.kazan.ticket.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Completes a drill ticket that reached DONE: it records the evidence the drill proves and opens the next drill
 * of a recurring series.
 *
 * Bigger picture:
 * A drill is an ordinary Kazan ticket of type DRILL, so its completion belongs to the ticket domain. The
 * compliance domain creates no tickets, so this service joins the two: it reads the ticket through
 * {@link com.korur.oba.apps.kazan.ticket.service.TicketQueryService} and writes through
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService} and
 * {@link com.korur.oba.apps.kazan.ticket.service.TicketService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface TicketDrillService {

    /**
     * Purpose:
     * Completes a ticket that reached DONE when it is a drill ticket; any other ticket is left alone.
     *
     * Bigger picture:
     * Runs inside the transaction of the move to DONE, whether a person or an agent's merged work made it, so a
     * failure rolls the move back. The ticket gets one TICKET evidence on its controls, collected by the actor,
     * valid until the next drill is due (no end for a one-off drill); a ticket without controls or with TICKET
     * evidence already gets none. A recurring drill opens one next drill ticket, due the completion day in UTC
     * plus the interval, unless a live one already follows the ticket. Reopening and closing a ticket again so
     * adds nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the ticket's board
     * @param ticketId the ticket that reached DONE
     * @param actorId the person who moved it, or the agent the move was made for
     */
    void completeDrillTicket(UUID organizationId, UUID ticketId, UUID actorId);
}
