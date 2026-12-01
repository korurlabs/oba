package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published when a ticket update removes assignees from a ticket, inside the transaction of the
 * update. An agent among the removed users loses its open run on the ticket in the same transaction,
 * so its session's next call is refused as soon as the update commits.
 *
 * It is published before {@link TicketAssigneesAddedEvent} of the same update, so replacing one agent
 * by another cancels the first agent's run before the second one's is queued.
 *
 * @param organizationId organization of the ticket's board
 * @param ticketId       the ticket
 * @param removedUserIds the users the update removed as assignees, not empty
 * @param actorId        the user who made the change
 */
public record TicketAssigneesRemovedEvent(UUID organizationId,
                                          UUID ticketId,
                                          List<UUID> removedUserIds,
                                          UUID actorId) {

    public TicketAssigneesRemovedEvent {
        removedUserIds = List.copyOf(removedUserIds);
    }
}
