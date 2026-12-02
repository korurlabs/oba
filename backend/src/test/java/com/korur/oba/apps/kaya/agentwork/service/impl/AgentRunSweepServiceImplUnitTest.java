package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunSweepServiceLogConstant.APPROVED_BUILD_FAILED;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.run;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The sweep of stuck runs with every collaborator mocked: a fire nobody answered is fired again
 * until its fires are used up and then fails as lost, a run past its deadline times out, a run
 * whose ticket is gone, DONE or no longer the agent's is cancelled, and a healthy run is left
 * alone. A run another instance changed first is not reported again.
 */
@ExtendWith(MockitoExtension.class)
class AgentRunSweepServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID AGENT_USER_ID = UUID.randomUUID();
    private static final int MAX_FIRES_PER_RUN = 2;

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentPullRequestService agentPullRequestService;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private AgentTicketLock agentTicketLock;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private GithubClient githubClient;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private LoggingService loggingService;
    @Mock
    private FileScopeOverlap fileScopeOverlap;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentRunService agentRunService;

    private AgentPullRequestProperties properties;
    private AgentRunSweepServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AgentPullRequestProperties();
        properties.setMaxFiresPerRun(MAX_FIRES_PER_RUN);
        service = new AgentRunSweepServiceImpl(agentRunRepository, agentTicketQueryService, agentPullRequestRepository, agentPullRequestService,
                properties, agentRunTicketReporter, agentTicketLock, githubClient, applicationEventPublisher,
                new TransactionTemplate(transactionManager), Clock.fixed(AT, ZoneOffset.UTC), loggingService, fileScopeOverlap,
                agentPlanVersionRepository, agentRunService);
    }

    @Nested
    class RecoverFires {

        @Test
        void claimedFireNeverAnswered_isFiredAgain() {
            AgentRun run = firedRun(null, 1, minutesAgo(16));
            when(agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(), 0, AT)).thenReturn(1);

            assertEquals(1, service.recoverFires());

            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(ORGANIZATION_ID,
                    AGENT_USER_ID));
            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
        }

        @Test
        void firedWithoutAStartAndFiresUsedUp_failsAsLostAndReportsIt() {
            AgentRun run = firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16));
            when(agentRunRepository.end(run.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(1);

            assertEquals(1, service.recoverFires());

            verify(agentRunRepository, never()).unfire(any(), any(), any(), anyInt(), any());
            // The ticket row is taken before the run row, so a person's change of the ticket never deadlocks.
            InOrder order = inOrder(agentTicketLock, agentRunRepository, agentRunTicketReporter);
            order.verify(agentTicketLock).lock(any(), eq(TICKET_ID));
            order.verify(agentRunRepository).end(run.getId(), AgentRunState.FAILED,
                    AgentPullRequestConstant.REASON_FIRE_LOST, null, AgentRunConstant.QUEUED_STATES, AT);
            order.verify(agentRunTicketReporter).reportEnd(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_FIRE_LOST, AgentRunKind.BUILD, MAX_FIRES_PER_RUN,
                            AgentRunConstant.NO_SESSION_URL));
        }

        @Test
        void refusedForTheVendorLimit_isFiredAgainWithoutCounting() {
            AgentRun run = firedRun(RoutineFireStatus.RATE_LIMITED, MAX_FIRES_PER_RUN, minutesAgo(6));
            when(agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(), 1, AT)).thenReturn(1);

            assertEquals(1, service.recoverFires());

            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
        }

        @Test
        void firedWithinTheStartWait_isLeftAlone() {
            firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(14));

            assertEquals(0, service.recoverFires());

            verify(agentRunRepository, never()).unfire(any(), any(), any(), anyInt(), any());
            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        @Test
        void changedByAnotherInstanceFirst_isNotFiredOrReportedAgain() {
            AgentRun run = firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16));
            when(agentRunRepository.end(run.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(0);

            assertEquals(0, service.recoverFires());

            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        @Test
        void startedAfterTheSweepReadIt_isNotEnded() {
            // The session starts the run between the sweep's read and its end, so no QUEUED row is left.
            AgentRun run = firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16));
            when(agentRunRepository.end(run.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(0);

            assertEquals(0, service.recoverFires());

            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(),
                    eq(AgentRunConstant.OPEN_STATES), any());
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        /** A QUEUED run the sweep reads as fired at the given time, with its answer and fire count. */
        private AgentRun firedRun(RoutineFireStatus status, int fireCount, Instant firedAt) {
            AgentRun run = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD, AgentRunState.QUEUED);
            run.setFireStatus(status);
            run.setFireCount(fireCount);
            run.setFiredAt(firedAt);
            when(agentRunRepository.findAllByStateAndFiredAtBeforeOrderByFiredAtAsc(AgentRunState.QUEUED,
                    AT.minus(properties.getRefireWait()))).thenReturn(List.of(run));
            return run;
        }
    }

    @Nested
    class EndOverdueRuns {

        @Test
        void runPastItsDeadline_timesOutAndReportsIt() {
            AgentRun run = overdueRun();
            when(agentRunRepository.end(run.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT))
                    .thenReturn(1);

            assertEquals(1, service.endOverdueRuns());

            // The ticket row is taken before the run row, so a person's change of the ticket never deadlocks.
            InOrder order = inOrder(agentTicketLock, agentRunRepository, agentRunTicketReporter);
            order.verify(agentTicketLock).lock(any(), eq(TICKET_ID));
            order.verify(agentRunRepository).end(run.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT);
            order.verify(agentRunTicketReporter).reportEnd(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_TIMED_OUT, AgentRunKind.BUILD,
                            "https://claude.ai/code/session_overdue"));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(ORGANIZATION_ID,
                    AGENT_USER_ID));
        }

        @Test
        void finishedMeanwhile_isNotReported() {
            AgentRun run = overdueRun();
            when(agentRunRepository.end(run.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT))
                    .thenReturn(0);

            assertEquals(0, service.endOverdueRuns());

            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        private AgentRun overdueRun() {
            AgentRun run = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD, AgentRunState.RUNNING);
            run.setDeadlineAt(minutesAgo(1));
            run.setSessionUrl("https://claude.ai/code/session_overdue");
            when(agentRunRepository.findAllByStateAndDeadlineAtBefore(AgentRunState.RUNNING, AT))
                    .thenReturn(List.of(run));
            return run;
        }
    }

    @Nested
    class CancelOrphanRuns {

        @Test
        void ticketGone_cancelsTheRun() {
            AgentRun run = openRun();
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.empty());
            stubEnd(run, AgentRunConstant.REASON_TICKET_DELETED);

            assertEquals(1, service.cancelOrphanRuns());
        }

        @Test
        void ticketDone_cancelsTheRun() {
            AgentRun run = openRun();
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.of(ticket(AgentTicketStage.DONE)));
            stubEnd(run, AgentRunConstant.REASON_TICKET_DONE);

            assertEquals(1, service.cancelOrphanRuns());
        }

        @Test
        void agentNoLongerAssigned_cancelsTheRun() {
            AgentRun run = openRun();
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS)));
            when(agentTicketQueryService.isAgentAssigned(TICKET_ID, AGENT_USER_ID)).thenReturn(false);
            stubEnd(run, AgentRunConstant.REASON_AGENT_UNASSIGNED);

            assertEquals(1, service.cancelOrphanRuns());
        }

        @Test
        void ticketStillAssignedToTheAgent_leavesTheRunAlone() {
            openRun();
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS)));
            when(agentTicketQueryService.isAgentAssigned(TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            assertEquals(0, service.cancelOrphanRuns());

            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
        }

        private AgentRun openRun() {
            AgentRun run = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findAllByStateIn(AgentRunConstant.OPEN_STATES)).thenReturn(List.of(run));
            return run;
        }

        private void stubEnd(AgentRun run, String reason) {
            when(agentRunRepository.end(eq(run.getId()), eq(AgentRunState.CANCELLED), eq(reason), isNull(),
                    eq(AgentRunConstant.OPEN_STATES), eq(AT))).thenReturn(1);
        }

        private AgentTicket ticket(AgentTicketStage stage) {
            return AgentTicket.builder().id(TICKET_ID).stage(stage).build();
        }
    }

    @Nested
    class QueueApprovedBuilds {

        @Test
        void approvedPlansWithoutABuild_asksForEachBuildAndCountsTheQueuedOnes() {
            AgentPlanVersion queued = approvedPlan();
            AgentPlanVersion agentNotStartable = approvedPlan();
            approvedWithoutBuild(queued, agentNotStartable);
            when(agentRunService.queueApprovedBuild(ORGANIZATION_ID, TICKET_ID, queued.getId())).thenReturn(true);
            when(agentRunService.queueApprovedBuild(ORGANIZATION_ID, TICKET_ID, agentNotStartable.getId())).thenReturn(false);

            assertEquals(1, service.queueApprovedBuilds());

            verify(agentRunService).queueApprovedBuild(ORGANIZATION_ID, TICKET_ID, queued.getId());
            verify(agentRunService).queueApprovedBuild(ORGANIZATION_ID, TICKET_ID, agentNotStartable.getId());
        }

        @Test
        void oneBuildCannotBeQueued_logsItAtErrorAndStillQueuesTheOthers() {
            AgentPlanVersion failing = approvedPlan();
            AgentPlanVersion queued = approvedPlan();
            approvedWithoutBuild(failing, queued);
            IllegalStateException failure = new IllegalStateException("database unavailable");
            when(agentRunService.queueApprovedBuild(ORGANIZATION_ID, TICKET_ID, failing.getId())).thenThrow(failure);
            when(agentRunService.queueApprovedBuild(ORGANIZATION_ID, TICKET_ID, queued.getId())).thenReturn(true);

            assertEquals(1, service.queueApprovedBuilds());

            verify(loggingService).error(any(), eq(LogLayer.SERVICE), eq(APPROVED_BUILD_FAILED), eq(failure),
                    eq(failing.getId()), eq(TICKET_ID));
        }

        private AgentPlanVersion approvedPlan() {
            return AgentPlanVersion.builder()
                    .id(UUID.randomUUID())
                    .organizationId(ORGANIZATION_ID)
                    .ticketId(TICKET_ID)
                    .agentUserId(AGENT_USER_ID)
                    .build();
        }

        private void approvedWithoutBuild(AgentPlanVersion... plans) {
            when(agentPlanVersionRepository.findApprovedWithoutBuild(PlanReviewState.APPROVED, AgentRunKind.BUILD,
                    AgentRunConstant.OPEN_STATES)).thenReturn(List.of(plans));
        }
    }

    private static Instant minutesAgo(long minutes) {
        return AT.minus(Duration.ofMinutes(minutes));
    }
}
