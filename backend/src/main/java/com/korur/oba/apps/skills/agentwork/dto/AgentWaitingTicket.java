package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;

/**
 * A ticket on which an agent's work waits for people, as the morning reminder reads it: a plan that waits for a
 * decision, a build that waits for another ticket, or a run that failed and waits to be retried or taken over.
 *
 * @param organizationId the organization of the agent and the ticket
 * @param agentUserId    the agent whose work waits, whose daily update card gets the reminder
 * @param ticket         the ticket as it is now; a deleted ticket is never listed
 * @param phase          why the ticket waits: PLAN_WAITING, BUILD_WAITING or BACK_TO_TODO
 */
public record AgentWaitingTicket(UUID organizationId, UUID agentUserId, AgentTicketView ticket,
                                 AgentWorkPhase phase) {
}
