package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;

/**
 * Read operations on agent runs for other domains.
 */
public interface AgentRunQueryService {

    /**
     * Finds every agent run of a pull request of the organization: the run that opened it and
     * every other run of its ticket, each with the pull request's ticket, the person who owned the
     * run's agent when the run was created and the agent's current owner. The repository is
     * compared ignoring case, and a ticket or agent deleted since still counts.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the runs with their ticket and both agent owners, oldest first; empty when no run of
     *         the organization opened the pull request
     */
    List<AgentRunOfPullRequestProjection> findRunsOfPullRequest(UUID organizationId, String repositoryFullName,
                                                                int number);

    /**
     * Whether the ticket's title or description changed after the plan version was made: the digest
     * of the ticket's text now differs from the one the plan's run served. A changed ticket does not
     * replan; the approval view shows the flag, and the approver rejects with a comment or approves.
     * A ticket deleted since counts as changed.
     *
     * @param organizationId the organization
     * @param planId         the plan version
     * @return true when the ticket changed after the plan
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         organization has no such plan version
     */
    boolean isTicketChangedSincePlan(UUID organizationId, UUID planId);
}
