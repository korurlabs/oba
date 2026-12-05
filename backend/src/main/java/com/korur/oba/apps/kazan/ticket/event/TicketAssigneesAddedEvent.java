package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Published when a ticket create or update adds assignees to a ticket. Only the users the change
 * added are named, so an update that keeps an assignee does not start that assignee's work again.
 *
 * {@link com.korur.oba.apps.kazan.ticket.listener.TicketAgentRoutineListener} queues a run for an agent
 * among the added users inside the transaction of the change, so a refused run rolls the change back,
 * and the run is fired only after the commit, so a rolled-back assignment starts nothing. The actor's
 * kind travels with the event, because only an assignment a person made starts an agent. The agents
 * among the added users travel with it too: the change read every added user to assign it, so the
 * listener tells an assignment of people only, the usual one, without reading anything.
 *
 * @param organizationId    organization of the ticket's board
 * @param ticketId          the ticket
 * @param ticketKey         key of the ticket, "KZN-311"
 * @param addedUserIds      the users the change added as assignees, not empty
 * @param addedAgentUserIds the agents among the added users, in the same order; empty when only people
 *                          were added
 * @param actorId           the user who made the change
 * @param actorKind         the kind of that user
 */
public record TicketAssigneesAddedEvent(UUID organizationId,
                                        UUID ticketId,
                                        String ticketKey,
                                        List<UUID> addedUserIds,
                                        List<UUID> addedAgentUserIds,
                                        UUID actorId,
                                        UserKind actorKind) {

    public TicketAssigneesAddedEvent {
        addedUserIds = List.copyOf(addedUserIds);
        addedAgentUserIds = List.copyOf(addedAgentUserIds);
    }
}
