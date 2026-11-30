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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;

@ExtendWith(MockitoExtension.class)
class PullRequestRunLinkQueryServiceImplUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final int NUMBER = PullRequestApprovalMocks.NUMBER;

    @Mock
    private AgentRunQueryService agentRunQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private PullRequestRunLinkQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PullRequestRunLinkQueryServiceImpl(agentRunQueryService);
    }

    private static AgentRunOfPullRequestProjection run(UUID ticketId, String ticketKey, UUID agentOwnerUserId) {
        AgentRunOfPullRequestProjection run = mock(AgentRunOfPullRequestProjection.class);
        when(run.getTicketId()).thenReturn(ticketId);
        when(run.getTicketKey()).thenReturn(ticketKey);
        when(run.getAgentOwnerUserId()).thenReturn(agentOwnerUserId);
        return run;
    }

    @Nested
    class FindRunLink {

        @Test
        void pullRequestOpenedByAgentRun_linksTheTicketAndTheOwnerOfTheRunsAgent() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            UUID ownerId = UUID.randomUUID();
            AgentRunOfPullRequestProjection run = run(ticketId, "ACME-241", ownerId);
            when(agentRunQueryService.findRunOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(run));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, "ACME-241", ownerId));
        }

        @Test
        void agentWithoutOwner_linksTheTicketWithoutAnOwner() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            AgentRunOfPullRequestProjection run = run(ticketId, "ACME-241", null);
            when(agentRunQueryService.findRunOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(run));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, "ACME-241", null));
        }

        @Test
        void pullRequestNoAgentRunOpened_returnsEmpty() {
            // Arrange
            when(agentRunQueryService.findRunOfPullRequest(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).isEmpty();
        }
    }
}
