package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;

/**
 * Finds the agent runs of a pull request, for the approval view and the
 * four-eyes check: no owner of the agent of one of those runs may approve it.
 */
public interface PullRequestRunLinkQueryService {

    /**
     * Finds the agent runs of the organization's pull request: the run that opened it and every other run of its
     * ticket.
     *
     * @param organizationId     the organization that owns the GitHub integration
     * @param repositoryFullName the repository as "owner/name"
     * @param number             the pull request number
     * @return the pull request's ticket and every owner of the runs' agents, at each run and now; empty when no
     *         agent run opened the pull request
     */
    Optional<PullRequestRunLink> findRunLink(UUID organizationId, String repositoryFullName, int number);
}
