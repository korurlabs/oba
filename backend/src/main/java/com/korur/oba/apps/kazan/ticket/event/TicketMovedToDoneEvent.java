package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published inside the transaction of a ticket write that moves the ticket to DONE: a person's update,
 * or an agent's move for its run (a merged pull request, or the finish of a drill run on its DRILL
 * ticket). The work is then finished, so an agent's open run on it is cancelled in the same transaction,
 * and a finished drill ticket becomes the drill's evidence.
 *
 * @param organizationId organization of the ticket's board
 * @param ticketId       the ticket
 * @param actorId        the person who moved it, or the agent the move was made for
 */
public record TicketMovedToDoneEvent(UUID organizationId, UUID ticketId, UUID actorId) {
}
