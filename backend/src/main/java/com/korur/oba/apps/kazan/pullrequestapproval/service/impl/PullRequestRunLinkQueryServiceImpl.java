package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;
import com.korur.oba.shrine.agent.dto.AgentPullRequestRunOwners;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentPullRequestRunReader;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Implementation of the agent run lookup of a pull request.
 *
 * Agent work answers who owned the agents of the runs on the pull request, through
 * {@link AgentPullRequestRunReader}, so Kazan keeps no copy of those runs. Kazan adds the key of the pull
 * request's ticket from its own rows, through {@link AgentTicketReader#findAllByIds}, which still reads a ticket
 * deleted since, so the approval view names the ticket the agent worked on. A ticket whose row was removed for
 * good has no key, and its runs still refuse their owners. A pull request no agent run opened has no link: the
 * owner check then has nothing to compare, while the author, pusher and commit author checks still apply.
 *
 * Both reads run in one read-only transaction, so the owners and the key come from the same moment.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PullRequestRunLinkQueryServiceImpl implements PullRequestRunLinkQueryService {

    private final AgentPullRequestRunReader agentPullRequestRunReader;
    private final AgentTicketReader agentTicketReader;

    @Override
    public Optional<PullRequestRunLink> findRunLink(UUID organizationId, String repositoryFullName, int number) {
        return agentPullRequestRunReader.findRunOwners(organizationId, repositoryFullName, number)
                .map((AgentPullRequestRunOwners runs) -> new PullRequestRunLink(runs.ticketId(),
                        findTicketKey(organizationId, runs.ticketId()), runs.agentOwnerUserIds()));
    }

    private String findTicketKey(UUID organizationId, UUID ticketId) {
        AgentTicketView ticket = agentTicketReader.findAllByIds(organizationId, List.of(ticketId)).get(ticketId);
        return ticket == null ? null : ticket.key();
    }
}
