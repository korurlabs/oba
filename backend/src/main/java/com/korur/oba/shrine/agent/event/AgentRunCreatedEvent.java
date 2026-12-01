package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published by agent work inside the transaction that stores a new run of an agent on a ticket, of any
 * kind. The ticket app keeps its own copy of every run of its tickets, with the person who owned the run's
 * agent when the run was created, for the four-eyes rule of pull request approval: no owner of the agent of
 * a run of a pull request's ticket may approve it, and an agent can change hands between two runs.
 *
 * The consumer listens synchronously, so the copy commits with the run and a run is never stored without
 * it.
 *
 * @param organizationId   organization of the run
 * @param ticketId         the run's ticket
 * @param runId            the run
 * @param agentUserId      the agent that does the run
 * @param agentOwnerUserId the person who owned the agent when the run was created
 */
public record AgentRunCreatedEvent(UUID organizationId,
                                   UUID ticketId,
                                   UUID runId,
                                   UUID agentUserId,
                                   UUID agentOwnerUserId) {
}
