package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Write operations on Kazan's copy of the agent runs of its tickets, which the four-eyes check of pull
 * request approval reads: every run with the person who owned its agent when it was created, and the pull
 * request the run opened. Both writes join the caller's transaction, the one that stores the run or links
 * the pull request, so the copy commits with it.
 */
public interface PullRequestRunLinkService {

    /**
     * Records a new agent run on a ticket. A run recorded before, by a repeated event, stores nothing.
     *
     * @param organizationId   organization of the run
     * @param ticketId         the run's ticket
     * @param agentRunId       the run in agent work
     * @param agentUserId      the agent that does the run
     * @param agentOwnerUserId the person who owned the agent when the run was created
     * @return true when the run was recorded now, false when it was recorded before
     */
    boolean recordRun(UUID organizationId, UUID ticketId, UUID agentRunId, UUID agentUserId, UUID agentOwnerUserId);

    /**
     * Records the pull request an agent run opened, on the run's copy, recording the run as well when it is
     * not recorded yet.
     *
     * @param organizationId     organization of the run
     * @param repositoryFullName repository as "owner/name", as GitHub spelled it
     * @param number             pull request number
     * @param ticketId           the run's ticket, which the pull request is linked to
     * @param agentRunId         the run that opened the pull request
     * @param agentUserId        the agent that did the run
     * @param agentOwnerUserId   the person who owned the agent when the run was created
     */
    void recordPullRequest(UUID organizationId, String repositoryFullName, int number, UUID ticketId,
                           UUID agentRunId, UUID agentUserId, UUID agentOwnerUserId);
}
