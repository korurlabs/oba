package com.korur.oba.shrine.agent.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal

/**
 * The reads of a compliance drill run that agent work makes: whether the run still wants its agent, and the
 * drill it belongs to.
 *
 * A drill run of the compliance app (Kazan) is executed by one agent run of kind DRILL in agent work (Kaya),
 * and the two apps never import each other's packages. This interface sits in shrine, which both may use, so
 * Kazan implements it as a Spring bean and Kaya calls it without knowing Kazan. Both apps share one database
 * and one transaction, so every read sees the drill run as it is now, a change made earlier in the same
 * transaction included.
 *
 * Kaya reads through it when it claims a DRILL run for a fire and when it starts one
 * ({@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunServiceImpl}), serves the brief
 * ({@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunQueryServiceImpl}), ends orphaned runs
 * ({@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunSweepServiceImpl}) and locks the drill run
 * before it ends a DRILL run ({@link com.korur.oba.apps.kaya.agentwork.helper.AgentRunDrillReporter}).
 *
 * Every method is scoped by organization, so a drill run of another organization reads as unknown.
 */
public interface AgentDrillRunReader {

    /**
     * Whether the drill run still wants the agent to work on it: it exists in the organization, its status is
     * RUNNING and the agent is its assignee.
     *
     * @param organizationId the organization of the agent run
     * @param drillRunId     the drill run
     * @param agentUserId    the agent of the agent run
     * @return true when all three hold; false otherwise, also for a null drill run
     */
    boolean isLive(UUID organizationId, UUID drillRunId, UUID agentUserId);

    /**
     * Locks the drill run's row until the caller's transaction ends. Agent work calls it before it changes or
     * ends a DRILL run, because the compliance app takes the drill run row first when a person cancels the run
     * and then cancels its agent run; taking the rows in the same order keeps a cancel and an agent's call from
     * waiting on each other in a circle.
     *
     * Must run inside the caller's read-write transaction: a lock outside one would end at once, and the
     * database refuses a lock in a read-only one.
     *
     * @param organizationId the organization of the agent run
     * @param drillRunId     the drill run, may be null once its row was removed
     * @return true when the drill run exists in the organization and was locked; false otherwise, and then
     *         nothing is locked
     */
    boolean lock(UUID organizationId, UUID drillRunId);

    /**
     * Reads the drill a drill run belongs to, which the brief of a DRILL run names.
     *
     * @param organizationId the organization of the agent run
     * @param drillRunId     the drill run
     * @return the drill's id; empty for an unknown drill run, one of another organization or a null id
     */
    Optional<UUID> findDrillId(UUID organizationId, UUID drillRunId);
}
