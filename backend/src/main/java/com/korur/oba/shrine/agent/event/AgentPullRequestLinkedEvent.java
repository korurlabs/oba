package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published by agent work, in
 * {@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunServiceImpl}, inside the transaction of a
 * BUILD run's finish, once the pull request the run opened is linked to the run's ticket. The ticket app
 * shares the pull request in the organization's pull requests channel in the agent's name, so the team sees
 * it waiting for review without anyone sharing it by hand.
 *
 * The consumer, {@link com.korur.oba.apps.kazan.pullrequest.listener.AgentPullRequestShareListener}, listens
 * after the commit and on another thread: the share reads GitHub, and a share that fails must never roll
 * back the link or the run's end, which already happened. A finish that rolls back publishes nothing.
 *
 * @param organizationId     organization of the run
 * @param agentUserId        the agent that opened the pull request, the share's author
 * @param ticketId           the run's ticket, the share's related ticket
 * @param repositoryFullName the repository as "owner/name", as the GitHub installation spells it
 * @param githubRepositoryId GitHub's numeric ID of the repository, which a share names it by
 * @param number             the pull request's number in the repository
 * @param fileScope          the paths the approved plan expected to change, which choose reviewers when the
 *                           ticket names none
 */
public record AgentPullRequestLinkedEvent(UUID organizationId,
                                          UUID agentUserId,
                                          UUID ticketId,
                                          String repositoryFullName,
                                          long githubRepositoryId,
                                          int number,
                                          List<String> fileScope) {

    public AgentPullRequestLinkedEvent {
        // The published scope cannot change under the listener, and a plan without one gives an empty one.
        fileScope = buildFileScopeThatCannotChange(fileScope);
    }

    /**
     * The plan's file scope as a list that cannot change; empty when the plan named none.
     */
    private static List<String> buildFileScopeThatCannotChange(List<String> fileScope) {
        // A plan without a file scope gives an empty one.
        if (fileScope == null) {
            return List.of();
        }
        return List.copyOf(fileScope);
    }
}
