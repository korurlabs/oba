package com.korur.oba.apps.kazan.ticket.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;

/**
 * Purpose:
 * Completes a drill ticket that reached DONE: it opens the next drill ticket of a recurring series.
 *
 * Bigger picture:
 * A drill is an ordinary Kazan ticket of type DRILL, so its completion belongs to the ticket domain. The
 * completion records no compliance evidence: a person proves a drill with evidence of type DRILL that cites
 * the ticket. It reads the ticket through {@link com.korur.oba.apps.kazan.ticket.service.TicketQueryService}
 * and stores the next ticket through {@link com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper}, so
 * it does not depend on {@link com.korur.oba.apps.kazan.ticket.service.TicketService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-09
 */
public interface TicketDrillService {

    /**
     * Purpose:
     * Completes a ticket that reached DONE when it is a drill ticket; any other ticket is left alone.
     *
     * Bigger picture:
     * Runs inside the transaction of the move to DONE, whether a person or an agent's merged work made it, so a
     * failure rolls the move back. A recurring drill opens one next drill ticket, due the completion day in UTC
     * plus the interval, unless a live one already follows the ticket, so reopening and closing a ticket again
     * adds nothing. A one-off drill opens none. No evidence is recorded here.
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

    /**
     * Purpose:
     * Opens the next ticket of a recurring drill after a drill ticket reached DONE.
     *
     * Bigger picture:
     * The new ticket is a TODO ticket of type DRILL in the backlog of the same board, with the next key of the
     * board. It copies the title, the description verbatim, the priority, the control, the drill type, the
     * runbook of a procedure test, the five experiment fields of a chaos experiment (never the fault and target
     * an agent picked, so each drill of the series picks again), the scenario and the success criteria, the
     * interval, the assignees and the reviewers of the previous ticket, but not its outcome. The new ticket
     * names it as the previous drill ticket and is due on the given moment. Its creator is the previous ticket's
     * creator. Assignees and reviewers who are no longer active members with Kazan access
     * are left out, so the DONE that opens the ticket never fails on stale data. No
     * {@link com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent} is published: an agent among the
     * assignees starts no run until a person presses Start in Skills. The database allows one live next ticket per
     * drill ticket; {@link #completeDrillTicket} checks for one before it calls this.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the previous ticket's board
     * @param previousTicketId the drill ticket that reached DONE
     * @param dueDate the due date of the next drill
     * @return the new drill ticket
     */
    Ticket openNextDrillTicket(UUID organizationId, UUID previousTicketId, Instant dueDate);
}
