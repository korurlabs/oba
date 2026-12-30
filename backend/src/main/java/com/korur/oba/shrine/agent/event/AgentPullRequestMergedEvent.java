package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published by agent work, in
 * {@link com.korur.oba.apps.skills.agentwork.service.impl.AgentPullRequestServiceImpl}, inside the transaction
 * that records an agent's pull request as merged into its repository's default branch; a merge into another
 * branch publishes nothing, since that work has not reached the default branch yet. The ticket app marks every
 * share of that pull request in the pull requests channel MERGED, so the channel does not keep asking for a
 * review of work that is already in.
 *
 * The consumer, {@link com.korur.oba.apps.kazan.pullrequest.listener.AgentPullRequestShareListener}, listens
 * after the commit and on another thread: a share update that fails must never undo the recorded merge, and a
 * merge that rolls back publishes nothing.
 *
 * @param organizationId     organization that owns the GitHub integration and the shares
 * @param repositoryFullName the repository as "owner/name"
 * @param number             the pull request's number in the repository
 */
public record AgentPullRequestMergedEvent(UUID organizationId, String repositoryFullName, int number) {
}
