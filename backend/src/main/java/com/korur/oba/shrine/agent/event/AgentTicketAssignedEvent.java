package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Published by the ticket app for each agent a ticket create or update adds as an assignee, inside the
 * transaction of the change, so agent work can start on the ticket.
 *
 * An assignment of people only publishes nothing. Whether the agent may be started is decided by the
 * consumer, {@link com.korur.oba.apps.skills.agentwork.listener.AgentTicketListener}, which checks again that
 * the assignee is an agent of the organization and reads the ticket's stage through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader}. The consumer listens synchronously, so work
 * it refuses refuses the ticket change, and a change that rolls back leaves no work behind. Only an
 * assignment a person made starts an agent, so the actor's kind travels with the event. The actor's id
 * travels too, so a person whose assignment starts no plan run is told why.
 *
 * @param organizationId organization of the ticket's board
 * @param ticketId       the ticket
 * @param assigneeUserId the agent the change added as an assignee
 * @param actorKind      the kind of the user who made the change
 * @param actorId        the user who made the change
 */
public record AgentTicketAssignedEvent(UUID organizationId,
                                       UUID ticketId,
                                       UUID assigneeUserId,
                                       UserKind actorKind,
                                       UUID actorId) {
}
