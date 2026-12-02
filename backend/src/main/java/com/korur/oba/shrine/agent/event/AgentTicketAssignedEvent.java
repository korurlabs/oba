package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Published by the ticket app for each agent a ticket create or update adds as an assignee, inside the
 * transaction of the change, so agent work can start on the ticket without reading the ticket app.
 *
 * An assignment of people only publishes nothing. Whether the agent may be started is decided by the
 * consumer, which checks again that the assignee is an agent of the organization. The consumer listens
 * synchronously, so work it refuses refuses the ticket change, and a change that rolls back leaves no work
 * behind. Only an assignment a person made starts an agent, so the actor's kind travels with the event.
 *
 * The ticket's text and stage are those at the moment of the assignment, as the agent's plan run would read
 * them; the consumer keeps them in its copy of the ticket.
 *
 * @param organizationId    organization of the ticket's board
 * @param boardId           the ticket's board
 * @param ticketId          the ticket
 * @param ticketKey         key of the ticket, "KZN-311"
 * @param ticketTitle       title of the ticket
 * @param ticketDescription description of the ticket, or null when it has none
 * @param ticketStage       the ticket's stage; only an assignment in TODO starts an agent
 * @param assigneeUserId    the agent the change added as an assignee
 * @param actorKind         the kind of the user who made the change
 */
public record AgentTicketAssignedEvent(UUID organizationId,
                                       UUID boardId,
                                       UUID ticketId,
                                       String ticketKey,
                                       String ticketTitle,
                                       String ticketDescription,
                                       AgentTicketStage ticketStage,
                                       UUID assigneeUserId,
                                       UserKind actorKind) {
}
