package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.service.AgentRunQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;

/**
 * Implementation of the agent run lookup of a pull request.
 *
 * The link comes from the run that the agent's pull request record names,
 * so the owner check refuses the owner of the agent that opened the pull
 * request, also when that agent is not the one that made the plan. It
 * carries the owner the run recorded when it was created and the agent's
 * current owner, so giving the agent to another person does not let either
 * of them approve. A pull
 * request no agent run opened has no link: the owner check then has nothing
 * to compare, while the author, pusher and commit author checks still apply.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PullRequestRunLinkQueryServiceImpl implements PullRequestRunLinkQueryService {

    private final AgentRunQueryService agentRunQueryService;

    @Override
    public Optional<PullRequestRunLink> findRunLink(UUID organizationId, String repositoryFullName, int number) {
        return agentRunQueryService.findRunOfPullRequest(organizationId, repositoryFullName, number)
                .map(run -> new PullRequestRunLink(run.getTicketId(), run.getTicketKey(), run.getRunAgentOwnerUserId(),
                        run.getCurrentAgentOwnerUserId()));
    }
}
