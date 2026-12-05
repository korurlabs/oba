package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published by the ticket app when a ticket update removes assignees, inside the transaction of the update,
 * naming every removed user. An agent among them loses its open work on the ticket in the same transaction,
 * so its session's next call is refused as soon as the update commits; a person has no such work.
 *
 * Every removed user is named, because an agent that was deleted meanwhile can still hold open work and is
 * no longer found as a live user by the ticket app. It is published before the
 * {@link AgentTicketAssignedEvent} of the same update, so replacing one agent by another ends the first
 * agent's work before the second one's starts.
 *
 * @param organizationId   organization of the ticket's board
 * @param ticketId         the ticket
 * @param removedUserIds   the users the update removed as assignees, not empty
 */
public record AgentTicketUnassignedEvent(UUID organizationId, UUID ticketId, List<UUID> removedUserIds) {

    public AgentTicketUnassignedEvent {
        removedUserIds = List.copyOf(removedUserIds);
    }
}
