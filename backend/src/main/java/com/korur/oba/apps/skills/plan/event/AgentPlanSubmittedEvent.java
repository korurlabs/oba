package com.korur.oba.apps.skills.plan.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published inside the transaction that stored a new version of an AGENT plan, so the reviewer agent is asked for
 * its verdict once the version has committed and never for a version that rolled back.
 *
 * @param organizationId the organization of the plan
 * @param ticketId       the ticket of the plan
 * @param planId         the plan
 * @param versionId      the new version, the plan's latest when it was stored
 */
public record AgentPlanSubmittedEvent(UUID organizationId, UUID ticketId, UUID planId, UUID versionId) {
}
