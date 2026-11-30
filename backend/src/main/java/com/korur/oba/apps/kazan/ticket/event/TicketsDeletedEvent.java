package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published inside the transaction that deletes tickets, naming each deleted ticket with the
 * sub-tickets its delete takes along, so an agent's open run on any of them is cancelled in the same
 * transaction.
 *
 * @param organizationId organization of the tickets' board
 * @param ticketIds      the deleted tickets, sub-tickets included, not empty
 * @param actorId        the person who deleted them
 */
public record TicketsDeletedEvent(UUID organizationId, List<UUID> ticketIds, UUID actorId) {

    public TicketsDeletedEvent {
        ticketIds = List.copyOf(ticketIds);
    }
}
