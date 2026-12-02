package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_BRANCH;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.openPullRequest;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.run;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The loop on an agent's pull request with every collaborator mocked: a redelivered push changes
 * nothing, a green head moves the ticket to review, a red head is only recorded because the agent's
 * session fixes it, and the verdict waits while a run is open on the ticket.
 */
@ExtendWith(MockitoExtension.class)
class AgentPullRequestServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID AGENT_USER_ID = UUID.randomUUID();
    private static final String DELIVERY_ID = UUID.randomUUID().toString();

    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentPullRequestDeliveryRepository agentPullRequestDeliveryRepository;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentRunService agentRunService;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private GithubClient githubClient;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private LoggingService loggingService;
    @Mock
    private EntityManager entityManager;

    private AgentPullRequestServiceImpl service;
    private AgentRun openingRun;
    private AgentPullRequest pullRequest;

    @BeforeEach
    void setUp() {
        service = new AgentPullRequestServiceImpl(agentPullRequestRepository, agentPullRequestDeliveryRepository,
                agentRunRepository, agentRunService, new AgentPullRequestProperties(), agentRunTicketReporter,
                githubClient, applicationEventPublisher, new TransactionTemplate(transactionManager),
                Clock.fixed(AT, ZoneOffset.UTC), loggingService, entityManager);
        openingRun = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
        pullRequest = openPullRequest(ORGANIZATION_ID, TICKET_ID, openingRun.getId());
    }

    @Nested
    class ApplyPush {

        /**
         * A first push delivery records the new head and when it was pushed, and sets the CI verdict back
         * to PENDING, because the verdict of the old head says nothing about the new one.
         */
        @Test
        void firstDelivery_movesTheHeadAndWaitsForCiAgain() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, OTHER_SHA);

            assertTrue(moved);
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(AT, pullRequest.getHeadPushedAt());
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
        }

        @Test
        void redelivery_changesNothing() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 0);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, OTHER_SHA);

            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
        }

        @Test
        void unlinkedPullRequest_changesNothing() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 9)).thenReturn(Optional.empty());

            assertFalse(service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 9, OTHER_SHA));
            verify(agentPullRequestDeliveryRepository, never())
                    .insertIfAbsent(anyString(), anyString(), any(), any(), any());
        }

        private void stubDelivery(String event, int inserted) {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, event, AT, ORGANIZATION_ID,
                    pullRequest.getId())).thenReturn(inserted);
        }
    }

    @Nested
    class ApplyWorkflowRun {

        /**
         * A head whose only workflow run passed is GREEN: the ticket moves to IN_REVIEW and the agent
         * comments that the pull request is ready for review.
         */
        @Test
        void greenHead_movesTheTicketToReviewAndComments() {
            stubFinishedHead("success", 1);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(AgentPullRequestCiState.GREEN, pullRequest.getCiState());
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_LEFT_FOR_REVIEW, AgentTicketStage.IN_REVIEW);
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_CI_GREEN, 7));
        }

        /**
         * A head whose workflow run failed is recorded as RED and nothing more: the agent's session fixes
         * the checks itself, so the ticket keeps its status, nobody is asked to review it and no run is
         * queued.
         */
        @Test
        void redHead_isOnlyRecorded() {
            stubFinishedHead("failure", 1);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
            verifyNoInteractions(agentRunTicketReporter);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        /**
         * A workflow run delivery that GitHub sends again finds its delivery row, so the head keeps waiting
         * and the ticket is not moved or commented on twice.
         */
        @Test
        void redelivery_changesNothing() {
            stubFinishedHead("success", 0);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A fork that pushed the agent's head commit runs its own workflows on it. Their failure says
         * nothing about the agent's pull request, so the head keeps waiting for its own runs.
         */
        @Test
        void forkRunFailedOnTheSameHead_keepsWaiting() {
            // Arrange: a fork pushed the agent's head commit, and its own pull request's run failed
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(githubClient.listWorkflowRuns(REPOSITORY, HEAD_SHA)).thenReturn(List.of(
                    workflowRun(HEAD_SHA, "completed", "failure", "outsider/loop-it", HEAD_BRANCH)));

            // Act
            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            // Assert
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void runOpenOnTheTicket_defersTheVerdict() {
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            verify(githubClient, never()).listWorkflowRuns(anyString(), anyString());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
        }

        /**
         * A PENDING head whose only workflow run finished with the given conclusion, and no run open on
         * the ticket; the delivery is recorded as first or as a redelivery.
         */
        private void stubFinishedHead(String conclusion, int inserted) {
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(githubClient.listWorkflowRuns(REPOSITORY, HEAD_SHA))
                    .thenReturn(List.of(workflowRun(HEAD_SHA, "completed", conclusion)));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, GithubConstant.EVENT_WORKFLOW_RUN, AT,
                    ORGANIZATION_ID, pullRequest.getId())).thenReturn(inserted);
            // Only a first delivery reaches the agent lookup that the verdict is written in the name of.
            if (inserted == 1) {
                when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            }
        }
    }
}
