package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published by the compliance app when a person cancels a RUNNING drill run, inside the transaction of the
 * cancel and after it locked and wrote the drill run, so agent work cancels the agent run that executes it.
 *
 * The consumer, {@link com.korur.oba.apps.kaya.agentwork.listener.AgentDrillListener}, listens synchronously, so
 * the drill run and its agent run end together or not at all. The session's next call then gets a 409 and
 * stops.
 *
 * @param organizationId organization of the drill run
 * @param drillRunId     the cancelled drill run
 */
public record AgentDrillRunCancelledEvent(UUID organizationId,
                                          UUID drillRunId) {
}
