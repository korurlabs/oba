package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.projection.PullRequestAgentRunProjection;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.AgentRunOwnerRepository;

@ExtendWith(MockitoExtension.class)
class PullRequestRunLinkQueryServiceImplUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final int NUMBER = PullRequestApprovalMocks.NUMBER;

    @Mock
    private AgentRunOwnerRepository agentRunOwnerRepository;

    private final UUID organizationId = UUID.randomUUID();
    private PullRequestRunLinkQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PullRequestRunLinkQueryServiceImpl(agentRunOwnerRepository);
    }

    private static PullRequestAgentRunProjection run(UUID ticketId, String ticketKey, UUID runAgentOwnerUserId,
                                                     UUID currentAgentOwnerUserId) {
        PullRequestAgentRunProjection run = mock(PullRequestAgentRunProjection.class);
        when(run.getTicketId()).thenReturn(ticketId);
        when(run.getTicketKey()).thenReturn(ticketKey);
        when(run.getRunAgentOwnerUserId()).thenReturn(runAgentOwnerUserId);
        when(run.getCurrentAgentOwnerUserId()).thenReturn(currentAgentOwnerUserId);
        return run;
    }

    /**
     * A run after the first of the same pull request: the link takes the ticket from the first run, so only the
     * owners of this one are read.
     */
    private static PullRequestAgentRunProjection laterRun(UUID runAgentOwnerUserId, UUID currentAgentOwnerUserId) {
        PullRequestAgentRunProjection run = mock(PullRequestAgentRunProjection.class);
        when(run.getRunAgentOwnerUserId()).thenReturn(runAgentOwnerUserId);
        when(run.getCurrentAgentOwnerUserId()).thenReturn(currentAgentOwnerUserId);
        return run;
    }

    @Nested
    class FindRunLink {

        /**
         * A pull request one agent run opened links the run's ticket, the person who owned the agent at the run and its
         * current owner, so neither of them may approve it.
         */
        @Test
        void pullRequestOpenedByAgentRun_linksTheTicketTheOwnerAtTheRunAndTheCurrentOwner() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            UUID ownerAtRunId = UUID.randomUUID();
            UUID currentOwnerId = UUID.randomUUID();
            PullRequestAgentRunProjection run = run(ticketId, "ACME-241", ownerAtRunId, currentOwnerId);
            when(agentRunOwnerRepository.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of(run));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, "ACME-241",
                    Set.of(ownerAtRunId, currentOwnerId)));
        }

        /**
         * A pull request with a build run and a later fix run, made under different owners of the agent, links the
         * ticket of the first run, the owner of each run at the run and the current owner, so handing the agent over
         * lets none of them approve.
         */
        @Test
        void fixRunAfterTheAgentChangedHands_linksTheOwnersOfEveryRunAtTheRunAndNow() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            UUID openerOwnerAtRunId = UUID.randomUUID();
            UUID fixOwnerAtRunId = UUID.randomUUID();
            UUID currentOwnerId = UUID.randomUUID();
            PullRequestAgentRunProjection buildRun = run(ticketId, "ACME-241", openerOwnerAtRunId, currentOwnerId);
            PullRequestAgentRunProjection fixRun = laterRun(fixOwnerAtRunId, currentOwnerId);
            when(agentRunOwnerRepository.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of(buildRun, fixRun));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).isPresent();
            assertThat(link.get().ticketId()).isEqualTo(ticketId);
            assertThat(link.get().ticketKey()).isEqualTo("ACME-241");
            assertThat(link.get().agentOwnerUserIds())
                    .containsExactlyInAnyOrder(openerOwnerAtRunId, fixOwnerAtRunId, currentOwnerId);
        }

        /**
         * When the agent has no current owner, the link holds only the owners recorded at the build run and the fix
         * run.
         */
        @Test
        void agentWithoutCurrentOwner_linksOnlyTheOwnersAtTheRuns() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            UUID openerOwnerAtRunId = UUID.randomUUID();
            UUID fixOwnerAtRunId = UUID.randomUUID();
            PullRequestAgentRunProjection buildRun = run(ticketId, "ACME-241", openerOwnerAtRunId, null);
            PullRequestAgentRunProjection fixRun = laterRun(fixOwnerAtRunId, null);
            when(agentRunOwnerRepository.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of(buildRun, fixRun));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, "ACME-241",
                    Set.of(openerOwnerAtRunId, fixOwnerAtRunId)));
        }

        /**
         * A pull request no agent run opened has no link, so the owner check has nothing to compare.
         */
        @Test
        void pullRequestNoAgentRunOpened_returnsEmpty() {
            // Arrange
            when(agentRunOwnerRepository.findRunsOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of());

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).isEmpty();
        }
    }
}
