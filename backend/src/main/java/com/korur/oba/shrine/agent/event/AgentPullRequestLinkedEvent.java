package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published by agent work inside the transaction that links a pull request an agent's run opened to the
 * run's ticket. The ticket app records the link on its copy of the run, so pull request approval knows the
 * pull request's ticket, and through it every agent run of that ticket, without reading agent work.
 *
 * The consumer listens synchronously, so the link and its copy commit together: a pull request is never
 * linked to an agent's run while the approval check does not know it.
 *
 * @param organizationId     organization of the run
 * @param repositoryFullName the repository as "owner/name", as GitHub spells it
 * @param number             the pull request number
 * @param ticketId           the run's ticket, which the pull request is linked to
 * @param runId              the run that opened the pull request
 * @param agentUserId        the agent that did the run
 * @param agentOwnerUserId   the person who owned the agent when the run was created
 */
public record AgentPullRequestLinkedEvent(UUID organizationId,
                                          String repositoryFullName,
                                          int number,
                                          UUID ticketId,
                                          UUID runId,
                                          UUID agentUserId,
                                          UUID agentOwnerUserId) {
}
