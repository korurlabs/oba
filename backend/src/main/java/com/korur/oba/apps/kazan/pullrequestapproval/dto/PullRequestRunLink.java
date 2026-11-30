package com.korur.oba.apps.kazan.pullrequestapproval.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The agent run that opened a pull request, as far as an approval needs it.
 *
 * @param ticketId         the run's ticket
 * @param ticketKey        the ticket's key, for the approval view
 * @param agentOwnerUserId the person who owns the run's agent, null when the agent has no owner
 */
public record PullRequestRunLink(
        UUID ticketId,
        String ticketKey,
        UUID agentOwnerUserId
) {
}
