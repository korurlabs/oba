package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published inside the transaction of a person's ticket update that moves the ticket to DONE. The work
 * is then finished, so an agent's open run on it is cancelled in the same transaction.
 *
 * @param organizationId organization of the ticket's board
 * @param ticketId       the ticket
 * @param actorId        the person who moved it
 */
public record TicketMovedToDoneEvent(UUID organizationId, UUID ticketId, UUID actorId) {
}
