package com.korur.oba.apps.skills.agentwork.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Asks for the next queued run of an agent to be fired once the transaction that queued a run or
 * ended one has committed, so the agent's session never looks for a run that is not stored yet.
 *
 * @param organizationId the organization of the agent
 * @param agentUserId    the agent
 */
public record AgentRunFireRequestedEvent(UUID organizationId, UUID agentUserId) {
}
