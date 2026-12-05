package com.korur.oba.shrine.agent.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * The people who may not approve a pull request an agent opened, as agent work knows them: the owners of the
 * agents of every run on the pull request, and the ticket that ties those runs together.
 *
 * Agent work builds it from its own runs each time pull request approval asks, through
 * {@link com.korur.oba.shrine.agent.service.AgentPullRequestRunReader}, so the four-eyes check always sees every
 * run stored so far and the ticket app keeps no copy of them.
 *
 * @param ticketId          the ticket the pull request was opened for, which the approval stores as its linked
 *                          ticket; it stays the same after the ticket is deleted
 * @param agentOwnerUserIds every person who owned the agent of one of the runs when that run was created, and
 *                          every person who owns one of those agents now; never empty, since every run records its
 *                          agent's owner
 */
public record AgentPullRequestRunOwners(UUID ticketId, Set<UUID> agentOwnerUserIds) {
}
