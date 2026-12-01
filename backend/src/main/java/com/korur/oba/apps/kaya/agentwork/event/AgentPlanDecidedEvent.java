package com.korur.oba.apps.kaya.agentwork.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Announces that a person approved or rejected a plan version, so the run the decision asks for is
 * queued once the decision has committed and never for a decision that rolled back.
 *
 * @param organizationId the organization of the plan
 * @param ticketId       the ticket of the plan
 * @param planId         the decided version
 */
public record AgentPlanDecidedEvent(UUID organizationId, UUID ticketId, UUID planId) {
}
