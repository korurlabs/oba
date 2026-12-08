package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Published by agent work inside the transaction of a run change that reports on the run's ticket: a move
 * of the ticket, a comment, or both, each in the agent's name. The ticket app writes them, so agent work
 * reports on a ticket without writing the ticket app's tables.
 *
 * The consumer listens synchronously, so the report and the run change commit or roll back together: a
 * failed write refuses the run change, and a rolled-back change leaves nothing on the ticket.
 *
 * The move comes before the comment. It happens only while the ticket is in one of the allowed stages, so a
 * person's later move is never undone. It targets DONE in two cases: the agent's pull request was merged
 * into the repository's default branch, which a person did on GitHub, while the agent is still assigned to
 * the ticket; or a DRILL run finished its drill ticket, which the agent closes itself. Every other DONE
 * stays a person's decision. A ticket that is gone gets neither, and an agent that left the organization
 * writes no comment.
 *
 * @param organizationId    organization of the run
 * @param ticketId          the run's ticket
 * @param agentUserId       the agent the move and the comment are made for, the comment's author
 * @param comment           the comment, or null for a move alone
 * @param targetStage       the stage to move the ticket to, or null for a comment alone
 * @param allowedFromStages the stages the ticket may be in for the move; empty without a move
 */
public record AgentTicketUpdateRequestedEvent(UUID organizationId,
                                              UUID ticketId,
                                              UUID agentUserId,
                                              String comment,
                                              AgentTicketStage targetStage,
                                              Set<AgentTicketStage> allowedFromStages) {

    public AgentTicketUpdateRequestedEvent {
        allowedFromStages = allowedFromStages == null ? Set.of() : Set.copyOf(allowedFromStages);
    }
}
