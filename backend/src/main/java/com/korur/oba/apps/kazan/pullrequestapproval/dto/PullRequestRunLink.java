package com.korur.oba.apps.kazan.pullrequestapproval.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * The agent runs of a pull request, as far as an approval needs them: the
 * run that opened it and every other run of its ticket, such as a fix that
 * pushed to it later.
 *
 * The owners hold, for every one of those runs, the person who owned its
 * agent when the run was created and the person who owns that agent now. An
 * agent can be given to another person between the run that opened the pull
 * request and a later run that pushed to it, and after the last run, so each
 * of those people is refused.
 *
 * Built by {@link com.korur.oba.apps.kazan.pullrequestapproval.service.impl.PullRequestRunLinkQueryServiceImpl}
 * from the owners agent work reports through {@link com.korur.oba.shrine.agent.service.AgentPullRequestRunReader}
 * and the ticket's key from Kazan's own rows.
 *
 * @param ticketId          the pull request's ticket
 * @param ticketKey         the ticket's key, for the approval view; null when the ticket's row was removed for good
 * @param agentOwnerUserIds every person who owned the agent of one of the runs when that run was created or owns
 *                          it now; never empty, since every run records its agent's owner
 */
public record PullRequestRunLink(
        UUID ticketId,
        String ticketKey,
        Set<UUID> agentOwnerUserIds
) {
}
