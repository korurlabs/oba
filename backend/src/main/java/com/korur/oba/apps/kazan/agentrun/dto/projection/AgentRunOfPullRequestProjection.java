package com.korur.oba.apps.kazan.agentrun.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The agent run that opened a pull request, with its ticket, the person who
 * owned its agent when the run was created and the agent's current owner, a
 * row of
 * {@link com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository#findRunOfPullRequest}.
 */
public interface AgentRunOfPullRequestProjection {

    /**
     * @return the ID of the run that opened the pull request
     */
    UUID getRunId();

    /**
     * @return the agent user that did the run
     */
    UUID getAgentUserId();

    /**
     * @return the ticket the pull request was opened for
     */
    UUID getTicketId();

    /**
     * @return the ticket's key, also when the ticket was deleted since
     */
    String getTicketKey();

    /**
     * @return the person who owned the run's agent when the run was created; never null
     */
    UUID getRunAgentOwnerUserId();

    /**
     * @return the person who owns the run's agent now; null when the agent has no owner any more
     */
    UUID getCurrentAgentOwnerUserId();
}
