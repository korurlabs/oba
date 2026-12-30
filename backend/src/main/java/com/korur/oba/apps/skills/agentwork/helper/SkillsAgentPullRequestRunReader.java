package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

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
import com.korur.oba.apps.skills.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.shrine.agent.dto.AgentPullRequestRunOwners;
import com.korur.oba.shrine.agent.service.AgentPullRequestRunReader;

/**
 * Skills' answer to the four-eyes check of pull request approval: the implementation of
 * {@link AgentPullRequestRunReader}, the one bean Kazan's approval calls to learn who owned the agents of the
 * runs on a pull request.
 *
 * The runs are read from Skills' own tables each time, through
 * {@link AgentRunQueryService#findRunsOfPullRequest}: the run the pull request record names, so the owner of the
 * agent that opened the pull request counts also when another agent made the plan, and every other run of the
 * ticket, so a later fix that pushed to the pull request counts as well. Of every run it keeps the owner the run
 * recorded when it was created and the agent's current owner, so giving an agent to another person lets none of
 * them approve. An agent without a current owner adds no one from that side.
 */
@Component
@RequiredArgsConstructor
public class SkillsAgentPullRequestRunReader implements AgentPullRequestRunReader {

    private final AgentRunQueryService agentRunQueryService;

    @Override
    public Optional<AgentPullRequestRunOwners> findRunOwners(UUID organizationId, String repositoryFullName,
                                                             int number) {
        List<AgentRunOfPullRequestProjection> runs = agentRunQueryService.findRunsOfPullRequest(organizationId,
                repositoryFullName, number);
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> agentOwnerUserIds = runs.stream()
                .flatMap((AgentRunOfPullRequestProjection run) -> Stream.of(run.getRunAgentOwnerUserId(),
                        run.getCurrentAgentOwnerUserId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
        // Every row carries the pull request's own ticket, so the first one names it.
        return Optional.of(new AgentPullRequestRunOwners(runs.getFirst().getTicketId(), agentOwnerUserIds));
    }
}
