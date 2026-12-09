package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.shrine.agent.dto.AgentPullRequestRunOwners;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentPullRequestRunReader;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

@ExtendWith(MockitoExtension.class)
class PullRequestRunLinkQueryServiceImplUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final int NUMBER = PullRequestApprovalMocks.NUMBER;

    @Mock
    private AgentPullRequestRunReader agentPullRequestRunReader;

    @Mock
    private AgentTicketReader agentTicketReader;

    private final UUID organizationId = UUID.randomUUID();
    private PullRequestRunLinkQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PullRequestRunLinkQueryServiceImpl(agentPullRequestRunReader, agentTicketReader);
    }

    private AgentTicketView ticket(UUID ticketId, boolean deleted) {
        return new AgentTicketView(ticketId, "ACME-241", "title", null, AgentTicketStage.IN_REVIEW, deleted,
                UUID.randomUUID(), organizationId, false, null);
    }

    /** Agent work reports the given owners of the runs on the pull request of the ticket. */
    private void runsReport(UUID ticketId, Set<UUID> owners) {
        when(agentPullRequestRunReader.findRunOwners(organizationId, REPOSITORY, NUMBER))
                .thenReturn(Optional.of(new AgentPullRequestRunOwners(ticketId, owners)));
    }

    @Nested
    class FindRunLink {

        /**
         * The link holds every owner agent work reports, unchanged, with the key of the pull request's ticket, so the
         * owner check refuses exactly the people agent work names.
         */
        @Test
        void pullRequestOpenedByAgentRun_linksTheTicketItsKeyAndEveryOwnerAgentWorkReports() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            Set<UUID> owners = Set.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            runsReport(ticketId, owners);
            when(agentTicketReader.findAllByIds(organizationId, List.of(ticketId)))
                    .thenReturn(Map.of(ticketId, ticket(ticketId, false)));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, "ACME-241", owners));
        }

        /**
         * A ticket deleted since the pull request was opened still gives its key, and its runs still refuse their
         * owners.
         */
        @Test
        void ticketDeletedSince_linksTheKeyAndTheOwners() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            Set<UUID> owners = Set.of(UUID.randomUUID());
            runsReport(ticketId, owners);
            when(agentTicketReader.findAllByIds(organizationId, List.of(ticketId)))
                    .thenReturn(Map.of(ticketId, ticket(ticketId, true)));

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, "ACME-241", owners));
        }

        /**
         * A ticket whose row was removed for good has no key, and its runs still refuse their owners: a missing key
         * never drops the link.
         */
        @Test
        void ticketRowRemoved_linksTheOwnersWithoutAKey() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            Set<UUID> owners = Set.of(UUID.randomUUID());
            runsReport(ticketId, owners);
            when(agentTicketReader.findAllByIds(organizationId, List.of(ticketId))).thenReturn(Map.of());

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).contains(new PullRequestRunLink(ticketId, null, owners));
        }

        /**
         * A pull request no agent run opened has no link, so the owner check has nothing to compare, and no ticket is
         * read.
         */
        @Test
        void pullRequestNoAgentRunOpened_returnsEmpty() {
            // Arrange
            when(agentPullRequestRunReader.findRunOwners(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());

            // Act
            Optional<PullRequestRunLink> link = service.findRunLink(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(link).isEmpty();
            verifyNoInteractions(agentTicketReader);
        }
    }
}
