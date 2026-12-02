package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.AgentRunOwnerRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class PullRequestRunLinkServiceImplUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final int NUMBER = PullRequestApprovalMocks.NUMBER;

    @Mock
    private AgentRunOwnerRepository agentRunOwnerRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private PullRequestRunLinkServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    /**
     * A run that is not stored yet is inserted, and recording it returns true.
     */
    @Test
    void recordRun_newRun_isRecorded() {
        when(agentRunOwnerRepository.insertIfAbsent(runId, organizationId, ticketId, agentId, ownerId)).thenReturn(1);

        boolean recorded = service.recordRun(organizationId, ticketId, runId, agentId, ownerId);

        assertThat(recorded).isTrue();
    }

    // A repeated event must not store the run twice nor fail the transaction that stored it.
    /**
     * A run stored before inserts no row, and recording it returns false.
     */
    @Test
    void recordRun_runRecordedBefore_recordsNothing() {
        when(agentRunOwnerRepository.insertIfAbsent(runId, organizationId, ticketId, agentId, ownerId)).thenReturn(0);

        boolean recorded = service.recordRun(organizationId, ticketId, runId, agentId, ownerId);

        assertThat(recorded).isFalse();
    }

    /**
     * Recording a pull request upserts it on the run's copy, with the repository, number, organization, ticket, agent
     * and owner of the run.
     */
    @Test
    void recordPullRequest_writesThePullRequestOnTheRunsCopy() {
        service.recordPullRequest(organizationId, REPOSITORY, NUMBER, ticketId, runId, agentId, ownerId);

        verify(agentRunOwnerRepository).upsertPullRequest(runId, REPOSITORY, NUMBER, organizationId, ticketId, agentId,
                ownerId);
    }
}
