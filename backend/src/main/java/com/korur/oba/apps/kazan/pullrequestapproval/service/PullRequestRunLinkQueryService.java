package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;

/**
 * Finds the agent run that opened a pull request, for the approval view and
 * the four-eyes check: the owner of that run's agent may not approve it.
 */
public interface PullRequestRunLinkQueryService {

    /**
     * Finds the agent run of the organization that opened the pull request.
     *
     * @param organizationId     the organization that owns the GitHub integration
     * @param repositoryFullName the repository as "owner/name"
     * @param number             the pull request number
     * @return the run's ticket, the agent's owner when the run was created and its current owner; empty when no
     *         agent run opened the pull request
     */
    Optional<PullRequestRunLink> findRunLink(UUID organizationId, String repositoryFullName, int number);
}
