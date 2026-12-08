package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published by the compliance app when a person presses Start on a drill, inside the transaction that stores
 * the drill run, so agent work queues the one agent run that executes it.
 *
 * The consumer, {@link com.korur.oba.apps.kaya.agentwork.listener.AgentDrillListener}, listens synchronously:
 * an agent that can no longer be fired refuses the run with a 422, which rolls the Start back, and a Start that
 * rolls back leaves no agent run behind. The routine is fired only after the commit.
 *
 * @param organizationId organization of the drill run
 * @param drillRunId     the drill run, already stored in the same transaction
 * @param agentUserId    the agent the drill run is assigned to
 */
public record AgentDrillRunRequestedEvent(UUID organizationId,
                                          UUID drillRunId,
                                          UUID agentUserId) {
}
