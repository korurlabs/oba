package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;

/**
 * Read operations on agent runs for other domains.
 */
public interface AgentRunQueryService {

    /**
     * Finds the agent run that opened a pull request of the organization, with the pull
     * request's ticket, the person who owned the run's agent when the run was created and the
     * agent's current owner. The repository is compared ignoring case, and a ticket or agent
     * deleted since still counts.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the run with its ticket and both agent owners; empty when no run of the
     *         organization opened the pull request
     */
    Optional<AgentRunOfPullRequestProjection> findRunOfPullRequest(UUID organizationId, String repositoryFullName,
                                                                   int number);
}
