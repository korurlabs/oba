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
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentPullRequestServiceLogConstant;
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
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.helper.AgentConfigPathMatcher;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The loop on an agent's pull request with every collaborator mocked: a redelivered push changes
 * nothing, each push counts once towards the cap, a green head moves the ticket to review, a red head is
 * only recorded because the agent's session fixes it, the verdict waits while a run is open on the
 * ticket, and the sweep reports merge conflicts and changes to agent configuration once per head.
 */
@ExtendWith(MockitoExtension.class)
class AgentPullRequestServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID AGENT_USER_ID = UUID.randomUUID();
    private static final String DELIVERY_ID = UUID.randomUUID().toString();
    private static final String SECOND_DELIVERY_ID = UUID.randomUUID().toString();
    private static final String THIRD_SHA = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678";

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
    private GithubApprovalsClient githubApprovalsClient;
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
                githubClient, githubApprovalsClient, new AgentConfigPathMatcher(), applicationEventPublisher,
                new TransactionTemplate(transactionManager),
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

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            assertTrue(moved);
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(AT, pullRequest.getHeadPushedAt());
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
        }

        /**
         * A push delivery that GitHub sends again finds its delivery row, so the push reports no move and the
         * pull request keeps its old head and its RED verdict.
         */
        @Test
        void redelivery_changesNothing() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 0);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
        }

        /**
         * A push to a pull request no agent run opened reports no move and records no delivery, since the loop
         * only follows the agents' pull requests.
         */
        @Test
        void unlinkedPullRequest_changesNothing() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 9)).thenReturn(Optional.empty());

            assertFalse(service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 9, HEAD_SHA, OTHER_SHA));
            verify(agentPullRequestDeliveryRepository, never())
                    .insertIfAbsent(anyString(), anyString(), any(), any(), any());
        }

        /**
         * GitHub sends the same push delivery twice: the first counts one push and records its head, and
         * the redelivery names the head already recorded, so it records no second delivery and the count
         * stays at one.
         */
        @Test
        void sameDeliveryTwice_countsThePushOnce() {
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);
            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            assertEquals(1, pullRequest.getFixRunsUsed());
            verify(agentPullRequestDeliveryRepository, times(1)).insertIfAbsent(DELIVERY_ID,
                    GithubConstant.EVENT_PULL_REQUEST, AT, ORGANIZATION_ID, pullRequest.getId());
        }

        /**
         * Two pushes delivered in the order they were made, each on top of the head before it: both move
         * the head and both count, so the pull request ends on the second push with two pushes used.
         */
        @Test
        void pushesInOrder_eachMoveTheHeadAndCount() {
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            stubSecondDelivery();

            boolean first = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);
            boolean second = service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, OTHER_SHA,
                    THIRD_SHA);

            assertTrue(first);
            assertTrue(second);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
        }

        /**
         * A push delivery that arrives after a later push was recorded names a head before it that is no
         * longer the recorded one: the head, its CI verdict and the count stay as they are, no delivery is
         * recorded, and the drop is logged, so the sweep settles the head from GitHub.
         */
        @Test
        void latePush_afterALaterPushWasRecorded_leavesThePullRequestAlone() {
            pullRequest.setHeadSha(THIRD_SHA);
            pullRequest.setFixRunsUsed(2);
            pullRequest.setCiState(AgentPullRequestCiState.GREEN);
            stubLock();

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            assertFalse(moved);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
            assertEquals(AgentPullRequestCiState.GREEN, pullRequest.getCiState());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
            verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.PUSH_OUT_OF_ORDER), eq(pullRequest.getId()), eq(DELIVERY_ID),
                    eq(HEAD_SHA), eq(OTHER_SHA), eq(THIRD_SHA));
        }

        /**
         * Two pushes are applied in order, then the first push is sent again under a fresh delivery ID, so
         * the delivery check cannot know it: it names the head before the first push, which is no longer the
         * recorded one, so it is dropped, the head stays on the second push and each push counted once.
         */
        @Test
        void replayedPushUnderAFreshDeliveryId_afterALaterPush_countsNothingMore() {
            String replayDeliveryId = UUID.randomUUID().toString();
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            stubSecondDelivery();
            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);
            service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, OTHER_SHA, THIRD_SHA);

            boolean replayed = service.applyPush(ORGANIZATION_ID, replayDeliveryId, REPOSITORY, 7, HEAD_SHA,
                    OTHER_SHA);

            assertFalse(replayed);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
            verify(agentPullRequestDeliveryRepository, never()).insertIfAbsent(eq(replayDeliveryId), anyString(),
                    any(), any(), any());
        }

        /**
         * An opened delivery names no head before the push, so it cannot show that its head follows the
         * recorded one: it moves nothing and counts nothing, and the sweep reads the head from GitHub.
         */
        @Test
        void openedDeliveryWithoutAnEarlierHead_leavesTheHeadToTheSweep() {
            stubLock();

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, null, OTHER_SHA);

            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
        }

        /**
         * The push that brings the count to the cap moves the ticket back to TODO and comments in the
         * agent's name how many pushes the pull request had, so a person takes over.
         */
        @Test
        void pushThatReachesTheCap_movesTheTicketToTodoAndComments() {
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes - 1);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            assertEquals(maxPushes, pullRequest.getFixRunsUsed());
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_FIX_RUNS_USED, 7, maxPushes));
            verify(loggingService, never()).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.FIX_CAP_EXCEEDED), eq(pullRequest.getId()), eq(7),
                    eq(maxPushes), eq(maxPushes), eq(TICKET_ID));
        }

        /**
         * A push after the cap was reached still counts, but the ticket was moved back on the push that
         * reached it, so it is not moved or commented on again.
         */
        @Test
        void pushAfterTheCap_countsWithoutMovingTheTicketAgain() {
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            assertEquals(maxPushes + 1, pullRequest.getFixRunsUsed());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A push past the cap logs a warning with the pull request, its number, the pushes counted, the cap
         * and the ticket, so a person sees a pull request that keeps getting pushes after its cap.
         */
        @Test
        void pushPastTheCap_logsAWarning() {
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, HEAD_SHA, OTHER_SHA);

            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.FIX_CAP_EXCEEDED), eq(pullRequest.getId()), eq(7),
                    eq(maxPushes + 1), eq(maxPushes), eq(TICKET_ID));
        }

        private void stubDelivery(String event, int inserted) {
            stubLock();
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, event, AT, ORGANIZATION_ID,
                    pullRequest.getId())).thenReturn(inserted);
        }

        /**
         * The second push delivery, under its own delivery ID, is new to Kaya.
         */
        private void stubSecondDelivery() {
            when(agentPullRequestDeliveryRepository.insertIfAbsent(SECOND_DELIVERY_ID,
                    GithubConstant.EVENT_PULL_REQUEST, AT, ORGANIZATION_ID, pullRequest.getId())).thenReturn(1);
        }

        /**
         * The pull request number resolves to the agent pull request, and its row is locked open.
         */
        private void stubLock() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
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

        /**
         * While a run is open on the ticket, a finished workflow run leaves the head PENDING without reading the
         * workflow runs or queuing a run, because the run's agent may still push to the branch; the sweeper
         * judges the head once the run has ended.
         */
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

    @Nested
    class Reconcile {

        /**
         * GitHub answers mergeable null while it still computes it after a push: the sweep posts no check
         * run, writes no comment and records no head, so the next sweep reads the pull request again.
         */
        @Test
        void mergeableNotYetKnown_waitsForTheNextSweep() {
            stubOnGithub(HEAD_SHA, null);
            filesOnGithub(true, "src/App.java");

            service.reconcile(pullRequest.getId());

            verifyNoInteractions(githubApprovalsClient, agentRunTicketReporter);
            assertNull(pullRequest.getConflictHeadSha());
        }

        /**
         * A head with merge conflicts gets one failing check run and one ticket comment in the agent's
         * name; the next sweep reads the same conflict on the same head and reports nothing again.
         */
        @Test
        void conflictOnTheHead_isReportedOncePerHead() {
            stubOnGithub(HEAD_SHA, false);
            filesOnGithub(true, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());
            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getConflictHeadSha());
            verify(githubApprovalsClient, times(1)).createConflictCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, HEAD_SHA));
        }

        /**
         * A head that was reported moves to a new head that still conflicts: the sweep records the push
         * and reports the new head again, with its own check run and comment.
         */
        @Test
        void newHeadStillInConflict_isReportedAgain() {
            pullRequest.setConflictHeadSha(HEAD_SHA);
            stubOnGithub(OTHER_SHA, false);
            filesOnGithub(true, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(OTHER_SHA, pullRequest.getConflictHeadSha());
            verify(githubApprovalsClient).createConflictCheckRun(REPOSITORY, OTHER_SHA, pullRequest.getId().toString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, OTHER_SHA));
        }

        /**
         * Without the approvals App oba can post no check run, so the ticket comment alone reports the
         * conflict, and the head is still recorded so the next sweep does not report it again.
         */
        @Test
        void approvalsAppNotConfigured_commentsWithoutACheckRun() {
            stubOnGithub(HEAD_SHA, false);
            filesOnGithub(true, "src/App.java");
            stubConflictReport(false);

            service.reconcile(pullRequest.getId());

            verify(githubApprovalsClient, never()).createConflictCheckRun(anyString(), anyString(), anyString());
            assertEquals(HEAD_SHA, pullRequest.getConflictHeadSha());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, HEAD_SHA));
        }

        /**
         * A check run post without a definite answer is thrown to the sweep, which logs it, but only after
         * the head was recorded and the ticket commented, so the person still learns of the conflict and
         * the next sweep does not repeat the failing post.
         */
        @Test
        void checkRunPostFails_isThrownAfterTheTicketComment() {
            stubOnGithub(HEAD_SHA, false);
            stubConflictReport(true);
            when(githubApprovalsClient.createConflictCheckRun(REPOSITORY, HEAD_SHA, pullRequest.getId().toString()))
                    .thenThrow(new GithubOutcomeUnknownException());

            assertThrows(GithubOutcomeUnknownException.class, () -> service.reconcile(pullRequest.getId()));

            assertEquals(HEAD_SHA, pullRequest.getConflictHeadSha());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, HEAD_SHA));
        }

        /**
         * A head that changes agent configuration next to other files gets one failing check run, one ticket
         * comment in the agent's name and a warning naming the matching paths; the head is recorded, so the
         * next sweep reads the same files again and reports nothing more.
         */
        @Test
        void headChangingAgentConfiguration_isReportedOncePerHead() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(true, "src/App.java", ".claude/settings.json");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());
            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient, times(1)).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, HEAD_SHA));
            verify(loggingService, times(1)).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_FOUND), eq(pullRequest.getId()), eq(7),
                    eq(HEAD_SHA), eq(true), eq(List.of(".claude/settings.json")));
        }

        /**
         * A recorded head moves to a later head that changes no agent configuration: the record is cleared,
         * which lifts the refusal of the agent's pushes, and nothing is reported.
         */
        @Test
        void laterHeadWithoutAgentConfiguration_clearsTheRecord() {
            pullRequest.setAgentConfigHeadSha(HEAD_SHA);
            stubOnGithub(OTHER_SHA, true);
            filesOnGithub(true, "src/App.java");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertNull(pullRequest.getAgentConfigHeadSha());
            verifyNoInteractions(githubApprovalsClient, agentRunTicketReporter);
            verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_CLEARED), eq(pullRequest.getId()),
                    eq(7), eq(OTHER_SHA));
        }

        /**
         * A recorded head moves to a later head that still changes agent configuration: the later head is
         * recorded and reported with its own check run and comment.
         */
        @Test
        void laterHeadStillChangingAgentConfiguration_isReportedAgain() {
            pullRequest.setAgentConfigHeadSha(HEAD_SHA);
            stubOnGithub(OTHER_SHA, true);
            filesOnGithub(true, "AGENTS.md");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, OTHER_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, OTHER_SHA));
        }

        /**
         * GitHub stops listing a pull request's files at 3000. A list cut off there may hide agent
         * configuration, so the head is recorded and reported as changing it although no listed path does.
         */
        @Test
        void fileListCutOff_countsAsChangingAgentConfiguration() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(false, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
        }

        /**
         * A push moved the head while the files were read: the files belong to a head that is no longer
         * recorded, so nothing is recorded or reported, and the next sweep reads the new head.
         */
        @Test
        void headMovedWhileTheFilesWereRead_recordsNothing() {
            stubOnGithub(HEAD_SHA, true);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenAnswer((InvocationOnMock invocation) -> {
                pullRequest.setHeadSha(OTHER_SHA);
                return new GithubPullRequestFileListPayload(
                        List.of(new GithubPullRequestFilePayload(".kaya/agent.yaml", null, "added")), true);
            });
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());

            assertNull(pullRequest.getAgentConfigHeadSha());
            verifyNoInteractions(githubApprovalsClient, agentRunTicketReporter);
        }

        /**
         * Without the approvals App oba can post no check run, so the record and the ticket comment are the
         * whole report, and the missing App is logged.
         */
        @Test
        void agentConfigurationWithoutApprovalsApp_recordsAndCommentsWithoutACheckRun() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(true, ".mcp.json");
            stubConflictReport(false);

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient, never()).createAgentConfigurationCheckRun(anyString(), anyString(),
                    anyString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, HEAD_SHA));
            verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_CHECK_RUN_NOT_CONFIGURED),
                    eq(pullRequest.getId()), eq(HEAD_SHA));
        }

        /**
         * When the run that opened the pull request is gone there is no agent to comment in the name of, but
         * the head is still recorded, because the refusal of the agent's pushes rests on the record.
         */
        @Test
        void agentConfigurationWithTheRunGone_isRecordedWithoutAComment() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(true, ".github/workflows/ci.yml");
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.empty());

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verifyNoInteractions(agentRunTicketReporter);
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
        }

        /**
         * A check run post without a definite answer is thrown to the sweep, which logs it, but only after
         * the head was recorded and the ticket commented; the next sweep finds the head recorded and does
         * not repeat the failing post.
         */
        @Test
        void agentConfigurationCheckRunPostFails_isThrownAfterTheRecordAndNotRetried() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(true, "docs/CLAUDE.md");
            stubConflictReport(true);
            when(githubApprovalsClient.createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString())).thenThrow(new GithubOutcomeUnknownException());

            assertThrows(GithubOutcomeUnknownException.class, () -> service.reconcile(pullRequest.getId()));
            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient, times(1)).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, HEAD_SHA));
        }

        /**
         * GitHub shows another head than the recorded one, because its push delivery never came or was
         * dropped as out of order: the sweep settles that head without a delivery ID, so it records no
         * delivery, and counts it as one push; a second sweep reads the same head and counts nothing more.
         */
        @Test
        void headMovedOnGithub_isSettledWithoutADeliveryAndCountedOnce() {
            stubOnGithub(OTHER_SHA, true);
            filesOnGithub(true, "src/App.java");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());
            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
        }

        /**
         * The changed files GitHub lists for the pull request, by path, and whether the list is whole.
         */
        private void filesOnGithub(boolean complete, String... paths) {
            List<GithubPullRequestFilePayload> files = Arrays.stream(paths)
                    .map((String path) -> new GithubPullRequestFilePayload(path, null, "modified"))
                    .toList();
            when(githubClient.listPullRequestFiles(REPOSITORY, 7))
                    .thenReturn(new GithubPullRequestFileListPayload(files, complete));
        }

        /**
         * An open pull request whose CI verdict is already in, so the sweep's CI step reads nothing, and
         * which GitHub reports as open on the given head with the given mergeable answer.
         */
        private void stubOnGithub(String headOnGithub, Boolean mergeable) {
            pullRequest.setCiState(AgentPullRequestCiState.GREEN);
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenReturn(Optional.of(new GithubPullRequestPayload(7,
                    "Build", GithubPullRequestState.OPEN, "agent-bot", Instant.EPOCH, pullRequest.getUrl(),
                    HEAD_BRANCH, "main", headOnGithub, REPOSITORY, mergeable)));
        }

        /**
         * The locks and the agent lookup a conflict report goes through, with the approvals App
         * configured or not.
         */
        private void stubConflictReport(boolean approvalsAppConfigured) {
            when(githubApprovalsClient.isConfigured()).thenReturn(approvalsAppConfigured);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }
    }
}
