package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.projection.PullRequestAgentRunProjection;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.AgentRunOwnerRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;

/**
 * Implementation of the agent run lookup of a pull request, read from
 * Kazan's own copy of the agent runs of its tickets.
 *
 * The runs are the one the agent's pull request record names, so the owner
 * check refuses the owner of the agent that opened the pull request also when
 * that agent is not the one that made the plan, and every other run of the
 * ticket, so a later fix that pushed to the pull request counts as well. Of
 * every run it keeps the owner the run recorded when it was created and the
 * agent's current owner, so giving an agent to another person does not let
 * any of them approve. An agent without a current owner adds no one from
 * that side. A pull request no agent run opened has no link: the owner check
 * then has nothing to compare, while the author, pusher and commit author
 * checks still apply.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PullRequestRunLinkQueryServiceImpl implements PullRequestRunLinkQueryService {

    private final AgentRunOwnerRepository agentRunOwnerRepository;

    @Override
    public Optional<PullRequestRunLink> findRunLink(UUID organizationId, String repositoryFullName, int number) {
        List<PullRequestAgentRunProjection> runs = agentRunOwnerRepository.findRunsOfPullRequest(organizationId,
                repositoryFullName, number);
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> agentOwnerUserIds = runs.stream()
                .flatMap((PullRequestAgentRunProjection run) -> Stream.of(run.getRunAgentOwnerUserId(),
                        run.getCurrentAgentOwnerUserId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
        PullRequestAgentRunProjection first = runs.getFirst();
        return Optional.of(new PullRequestRunLink(first.getTicketId(), first.getTicketKey(), agentOwnerUserIds));
    }
}
