package com.korur.oba.apps.kazan.pullrequestapproval.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The agent run that opened a pull request, as far as an approval needs it.
 *
 * Both owners are kept because an agent can be given to another owner after
 * its run opened the pull request: the person who owned it then and the
 * person who owns it now are both refused.
 *
 * @param ticketId                the run's ticket
 * @param ticketKey               the ticket's key, for the approval view
 * @param runAgentOwnerUserId     the person who owned the run's agent when the run was created, never null
 * @param currentAgentOwnerUserId the person who owns the run's agent now, null when the agent has no owner
 */
public record PullRequestRunLink(
        UUID ticketId,
        String ticketKey,
        UUID runAgentOwnerUserId,
        UUID currentAgentOwnerUserId
) {
}
