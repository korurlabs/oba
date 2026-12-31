package com.korur.oba.apps.skills.plan.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published inside the transaction that stored an APPROVE or REQUEST_CHANGES on an AGENT plan, so the
 * agent run the decision asks for is queued once the decision has committed and never for a decision
 * that rolled back.
 *
 * @param organizationId the organization of the plan
 * @param ticketId       the ticket of the plan
 * @param planId         the decided plan
 * @param versionId      the decided version, always the plan's latest
 */
public record AgentPlanReviewedEvent(UUID organizationId, UUID ticketId, UUID planId, UUID versionId) {
}
