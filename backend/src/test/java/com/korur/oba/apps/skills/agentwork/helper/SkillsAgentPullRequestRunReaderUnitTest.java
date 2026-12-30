package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.shrine.agent.dto.AgentPullRequestRunOwners;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SkillsAgentPullRequestRunReaderUnitTest {

    private static final String REPOSITORY = "KorurLabs/Oba";
    private static final int NUMBER = 42;

    @Mock
    private AgentRunQueryService agentRunQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private SkillsAgentPullRequestRunReader reader;

    @BeforeEach
    void setUp() {
        reader = new SkillsAgentPullRequestRunReader(agentRunQueryService);
    }

    private static AgentRunOfPullRequestProjection run(UUID ticketId, UUID runAgentOwnerUserId,
                                                       UUID currentAgentOwnerUserId) {
        AgentRunOfPullRequestProjection run = laterRun(runAgentOwnerUserId, currentAgentOwnerUserId);
        when(run.getTicketId()).thenReturn(ticketId);
        return run;
    }

    /**
     * A run after the first of the same pull request: the answer takes the ticket from the first run, so only the
     * owners of this one are read.
     */
    private static AgentRunOfPullRequestProjection laterRun(UUID runAgentOwnerUserId, UUID currentAgentOwnerUserId) {
        AgentRunOfPullRequestProjection run = mock(AgentRunOfPullRequestProjection.class);
        when(run.getRunAgentOwnerUserId()).thenReturn(runAgentOwnerUserId);
        when(run.getCurrentAgentOwnerUserId()).thenReturn(currentAgentOwnerUserId);
        return run;
    }

    /**
     * A pull request one agent run opened answers the run's ticket, the person who owned the agent at the run and its
     * current owner, so neither of them may approve it.
     */
    @Test
    void findRunOwners_pullRequestOpenedByAgentRun_answersTheTicketTheOwnerAtTheRunAndTheCurrentOwner() {
        // Arrange
        UUID ticketId = UUID.randomUUID();
        UUID ownerAtRunId = UUID.randomUUID();
        UUID currentOwnerId = UUID.randomUUID();
        List<AgentRunOfPullRequestProjection> runs = List.of(run(ticketId, ownerAtRunId, currentOwnerId));
        when(agentRunQueryService.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER)).thenReturn(runs);

        // Act
        Optional<AgentPullRequestRunOwners> owners = reader.findRunOwners(organizationId, REPOSITORY, NUMBER);

        // Assert
        assertThat(owners).contains(new AgentPullRequestRunOwners(ticketId, Set.of(ownerAtRunId, currentOwnerId)));
    }

    /**
     * A pull request with a build run and a later fix run, made under different owners of the agent, answers the
     * ticket, the owner of each run at the run and the current owner, so handing the agent over lets none of them
     * approve.
     */
    @Test
    void findRunOwners_fixRunAfterTheAgentChangedHands_answersTheOwnersOfEveryRunAtTheRunAndNow() {
        // Arrange
        UUID ticketId = UUID.randomUUID();
        UUID openerOwnerAtRunId = UUID.randomUUID();
        UUID fixOwnerAtRunId = UUID.randomUUID();
        UUID currentOwnerId = UUID.randomUUID();
        List<AgentRunOfPullRequestProjection> runs = List.of(run(ticketId, openerOwnerAtRunId, currentOwnerId),
                laterRun(fixOwnerAtRunId, currentOwnerId));
        when(agentRunQueryService.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER)).thenReturn(runs);

        // Act
        Optional<AgentPullRequestRunOwners> owners = reader.findRunOwners(organizationId, REPOSITORY, NUMBER);

        // Assert
        assertThat(owners).contains(new AgentPullRequestRunOwners(ticketId,
                Set.of(openerOwnerAtRunId, fixOwnerAtRunId, currentOwnerId)));
    }

    /**
     * When the agent has no current owner, as after its owner was removed, the answer holds only the owners recorded
     * at the build run and the fix run.
     */
    @Test
    void findRunOwners_agentWithoutCurrentOwner_answersOnlyTheOwnersAtTheRuns() {
        // Arrange
        UUID ticketId = UUID.randomUUID();
        UUID openerOwnerAtRunId = UUID.randomUUID();
        UUID fixOwnerAtRunId = UUID.randomUUID();
        List<AgentRunOfPullRequestProjection> runs = List.of(run(ticketId, openerOwnerAtRunId, null),
                laterRun(fixOwnerAtRunId, null));
        when(agentRunQueryService.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER)).thenReturn(runs);

        // Act
        Optional<AgentPullRequestRunOwners> owners = reader.findRunOwners(organizationId, REPOSITORY, NUMBER);

        // Assert
        assertThat(owners).contains(new AgentPullRequestRunOwners(ticketId,
                Set.of(openerOwnerAtRunId, fixOwnerAtRunId)));
    }

    /**
     * A person who owns two agents with runs on the pull request is one owner in the answer, refused once.
     */
    @Test
    void findRunOwners_onePersonOwnsTwoAgentsOfTheRuns_answersThatPersonOnce() {
        // Arrange
        UUID ticketId = UUID.randomUUID();
        UUID ownerOfBoth = UUID.randomUUID();
        List<AgentRunOfPullRequestProjection> runs = List.of(run(ticketId, ownerOfBoth, ownerOfBoth),
                laterRun(ownerOfBoth, ownerOfBoth));
        when(agentRunQueryService.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER)).thenReturn(runs);

        // Act
        Optional<AgentPullRequestRunOwners> owners = reader.findRunOwners(organizationId, REPOSITORY, NUMBER);

        // Assert
        assertThat(owners).contains(new AgentPullRequestRunOwners(ticketId, Set.of(ownerOfBoth)));
    }

    /**
     * A pull request no agent run opened has no answer, so the owner check has nothing to compare.
     */
    @Test
    void findRunOwners_pullRequestNoAgentRunOpened_answersEmpty() {
        // Arrange
        when(agentRunQueryService.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER)).thenReturn(List.of());

        // Act
        Optional<AgentPullRequestRunOwners> owners = reader.findRunOwners(organizationId, REPOSITORY, NUMBER);

        // Assert
        assertThat(owners).isEmpty();
    }
}
