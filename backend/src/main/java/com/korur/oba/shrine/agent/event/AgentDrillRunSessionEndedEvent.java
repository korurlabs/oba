package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentDrillSessionEnd;

/**
 * Published by agent work at every end of an agent run of kind DRILL (a finish, a fail, a time-out, a lost or
 * refused fire, a missing workflow, a cancel or an orphan cancel), inside the transaction that ends the run, so
 * the compliance app can fail the drill run when the session left it RUNNING.
 *
 * It is published only when the run ended in that transaction, never for a run that had ended before. The
 * drill run's row is locked before the agent run's, so the consumer can write the drill run without waiting.
 * The consumer listens synchronously in the same transaction; a drill run in a final status is left alone,
 * which is the case when the compliance app's own cancel or completion caused the end.
 *
 * @param organizationId organization of the agent run
 * @param drillRunId     the drill run the agent run executed
 * @param end            how the agent run ended; SUCCEEDED with the drill run still RUNNING means the agent
 *                       stopped without completing it
 * @param reason         the reason code the agent run recorded, such as DEADLINE_PASSED or the code the
 *                       session's fail gave; null for SUCCEEDED
 * @param detail         the free text the session's fail gave; null otherwise
 */
public record AgentDrillRunSessionEndedEvent(UUID organizationId,
                                             UUID drillRunId,
                                             AgentDrillSessionEnd end,
                                             String reason,
                                             String detail) {
}
