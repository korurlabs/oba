package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunDrillReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentDrillSessionEnd;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentDrillRunSessionEndedEvent;
import com.korur.oba.shrine.agent.service.AgentDrillRunReader;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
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
    private static final UUID DRILL_RUN_ID = UUID.randomUUID();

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
    private AgentTicketReader agentTicketReader;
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
    @Mock
    private AgentDrillRunReader agentDrillRunReader;

    private AgentPullRequestProperties properties;
    private AgentRunSweepServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AgentPullRequestProperties();
        properties.setMaxFiresPerRun(MAX_FIRES_PER_RUN);
        service = new AgentRunSweepServiceImpl(agentRunRepository, agentTicketReader, agentPullRequestRepository, agentPullRequestService,
                properties, agentRunTicketReporter, agentTicketLock, githubClient, applicationEventPublisher,
                new TransactionTemplate(transactionManager), Clock.fixed(AT, ZoneOffset.UTC), loggingService, fileScopeOverlap,
                agentPlanVersionRepository, agentRunService, agentDrillRunReader,
                new AgentRunDrillReporter(agentDrillRunReader, applicationEventPublisher, loggingService));
    }

    @Nested
    class RecoverFires {

        /**
         * A queued run claimed for a fire 16 minutes ago that never got an answer from the vendor is unfired with that
         * fire still counted, so the next fire claims it, and a fire is requested for its agent. The run is not ended,
         * because it has used only one of its two fires.
         */
        @Test
        void claimedFireNeverAnswered_isFiredAgain() {
            AgentRun run = firedRun(null, 1, minutesAgo(16));
            when(agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(), 0, AT)).thenReturn(1);

            assertEquals(1, service.recoverFires());

            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(ORGANIZATION_ID,
                    AGENT_USER_ID));
            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
        }

        /**
         * A run whose FIRED answer is 16 minutes old without a start and whose fires are used up fails as lost instead
         * of being fired again. The ticket row is locked before the run ends, and the ticket then gets the fire-lost
         * comment with the fire count and no session link.
         */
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

        /**
         * A fire the vendor refused for its rate limit six minutes ago is fired again after the shorter refire wait,
         * with the refused fire taken off the count, so it is not ended even though its fires are used up.
         */
        @Test
        void refusedForTheVendorLimit_isFiredAgainWithoutCounting() {
            AgentRun run = firedRun(RoutineFireStatus.RATE_LIMITED, MAX_FIRES_PER_RUN, minutesAgo(6));
            when(agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(), 1, AT)).thenReturn(1);

            assertEquals(1, service.recoverFires());

            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
        }

        /**
         * A run fired 14 minutes ago is still within the session's start wait, so the sweep recovers nothing: it
         * neither unfires nor ends the run, reports nothing on the ticket and requests no fire.
         */
        @Test
        void firedWithinTheStartWait_isLeftAlone() {
            firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(14));

            assertEquals(0, service.recoverFires());

            verify(agentRunRepository, never()).unfire(any(), any(), any(), anyInt(), any());
            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        /**
         * When the conditional end of a lost fire changes no row because another instance changed the run first, the
         * sweep counts nothing, reports nothing on the ticket and requests no fire, so the run is not reported twice.
         */
        @Test
        void changedByAnotherInstanceFirst_isNotFiredOrReportedAgain() {
            AgentRun run = firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16));
            when(agentRunRepository.end(run.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(0);

            assertEquals(0, service.recoverFires());

            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        /**
         * A run whose session started between the sweep's read and its end is not ended: the end names only the queued
         * states, never the open ones, so the started run keeps going, and nothing is reported or fired.
         */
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
    @DisplayName("recoverFires: DRILL runs whose fires are lost")
    class RecoverFiresOfDrillRuns {

        @Test
        @DisplayName("A DRILL run whose fires are used up fails as lost after its drill run is locked, and the end is reported instead of a ticket comment")
        void drillRunFiresUsedUp_failsAsLostAndReportsTheEnd() {
            // Arrange
            AgentRun run = asDrillRun(run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD,
                    AgentRunState.QUEUED));
            run.setFireStatus(RoutineFireStatus.FIRED);
            run.setFireCount(MAX_FIRES_PER_RUN);
            run.setFiredAt(minutesAgo(16));
            when(agentRunRepository.findAllByStateAndFiredAtBeforeOrderByFiredAtAsc(eq(AgentRunState.QUEUED), any()))
                    .thenReturn(List.of(run));
            when(agentRunRepository.end(run.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(1);

            // Act
            int recovered = service.recoverFires();

            // Assert
            assertEquals(1, recovered);
            InOrder order = inOrder(agentDrillRunReader, agentRunRepository);
            order.verify(agentDrillRunReader).lock(ORGANIZATION_ID, DRILL_RUN_ID);
            order.verify(agentRunRepository).end(run.getId(), AgentRunState.FAILED,
                    AgentPullRequestConstant.REASON_FIRE_LOST, null, AgentRunConstant.QUEUED_STATES, AT);
            verify(applicationEventPublisher).publishEvent(new AgentDrillRunSessionEndedEvent(ORGANIZATION_ID,
                    DRILL_RUN_ID, AgentDrillSessionEnd.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST, null));
            verifyNoInteractions(agentRunTicketReporter);
        }
    }

    @Nested
    class EndOverdueRuns {

        /**
         * A running run past its deadline times out: the ticket row is locked before the run ends, the ticket gets the
         * timed-out comment with the session link, and a fire is requested for the agent's freed slot.
         */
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

        /**
         * An overdue run whose conditional time-out changes no row, because it finished meanwhile, counts nothing,
         * reports nothing on the ticket and requests no fire.
         */
        @Test
        void finishedMeanwhile_isNotReported() {
            AgentRun run = overdueRun();
            when(agentRunRepository.end(run.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT))
                    .thenReturn(0);

            assertEquals(0, service.endOverdueRuns());

            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        @Test
        @DisplayName("A DRILL run past its deadline times out and reports the end to its drill run instead of a ticket")
        void drillRunPastItsDeadline_timesOutAndReportsTheEnd() {
            // Arrange
            AgentRun run = asDrillRun(overdueRun());
            when(agentRunRepository.end(run.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT))
                    .thenReturn(1);

            // Act
            int ended = service.endOverdueRuns();

            // Assert
            assertEquals(1, ended);
            verify(agentDrillRunReader).lock(ORGANIZATION_ID, DRILL_RUN_ID);
            verify(applicationEventPublisher).publishEvent(new AgentDrillRunSessionEndedEvent(ORGANIZATION_ID,
                    DRILL_RUN_ID, AgentDrillSessionEnd.TIMED_OUT, AgentPullRequestConstant.REASON_DEADLINE_PASSED,
                    null));
            verifyNoInteractions(agentRunTicketReporter);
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

        /**
         * An open run whose ticket no longer exists is cancelled with the ticket-deleted reason.
         */
        @Test
        void ticketGone_cancelsTheRun() {
            AgentRun run = openRun();
            when(agentTicketReader.findLive(ORGANIZATION_ID, TICKET_ID)).thenReturn(Optional.empty());
            stubEnd(run, AgentRunConstant.REASON_TICKET_DELETED);

            assertEquals(1, service.cancelOrphanRuns());
        }

        /**
         * An open run whose ticket is DONE is cancelled with the ticket-done reason.
         */
        @Test
        void ticketDone_cancelsTheRun() {
            AgentRun run = openRun();
            when(agentTicketReader.findLive(ORGANIZATION_ID, TICKET_ID)).thenReturn(Optional.of(ticket(AgentTicketStage.DONE)));
            stubEnd(run, AgentRunConstant.REASON_TICKET_DONE);

            assertEquals(1, service.cancelOrphanRuns());
        }

        /**
         * An open run whose ticket is still in progress but no longer assigned to the run's agent is cancelled with the
         * agent-unassigned reason.
         */
        @Test
        void agentNoLongerAssigned_cancelsTheRun() {
            AgentRun run = openRun();
            when(agentTicketReader.findLive(ORGANIZATION_ID, TICKET_ID)).thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS)));
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(false);
            stubEnd(run, AgentRunConstant.REASON_AGENT_UNASSIGNED);

            assertEquals(1, service.cancelOrphanRuns());
        }

        /**
         * An open run whose ticket is in progress and still assigned to the run's agent is not ended, and nothing is
         * counted as cancelled.
         */
        @Test
        void ticketStillAssignedToTheAgent_leavesTheRunAlone() {
            openRun();
            when(agentTicketReader.findLive(ORGANIZATION_ID, TICKET_ID)).thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS)));
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            assertEquals(0, service.cancelOrphanRuns());

            verify(agentRunRepository, never()).end(any(), any(), anyString(), any(), any(), any());
        }

        @Test
        @DisplayName("An open DRILL run whose drill run is no longer live is cancelled with DRILL_RUN_CLOSED and reported")
        void drillRunNotLive_cancelsTheRunAndReportsTheEnd() {
            // Arrange
            AgentRun run = asDrillRun(openRun());
            when(agentDrillRunReader.isLive(ORGANIZATION_ID, DRILL_RUN_ID, AGENT_USER_ID)).thenReturn(false);
            stubEnd(run, AgentRunConstant.REASON_DRILL_RUN_CLOSED);

            // Act
            int cancelled = service.cancelOrphanRuns();

            // Assert
            assertEquals(1, cancelled);
            verify(agentTicketReader, never()).findLive(any(), any());
            verify(applicationEventPublisher).publishEvent(new AgentDrillRunSessionEndedEvent(ORGANIZATION_ID,
                    DRILL_RUN_ID, AgentDrillSessionEnd.CANCELLED, AgentRunConstant.REASON_DRILL_RUN_CLOSED, null));
        }

        @Test
        @DisplayName("An open DRILL run whose drill run is live is left alone")
        void drillRunLive_leavesTheRunAlone() {
            // Arrange
            asDrillRun(openRun());
            when(agentDrillRunReader.isLive(ORGANIZATION_ID, DRILL_RUN_ID, AGENT_USER_ID)).thenReturn(true);

            // Act
            int cancelled = service.cancelOrphanRuns();

            // Assert
            assertEquals(0, cancelled);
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

        private AgentTicketView ticket(AgentTicketStage stage) {
            return new AgentTicketView(TICKET_ID, "KZN-311", "Title", null, stage, false, UUID.randomUUID(),
                    ORGANIZATION_ID);
        }
    }

    @Nested
    class QueueApprovedBuilds {

        /**
         * For every approved plan without a build, the sweep asks the run service to queue the build and counts only
         * the builds it queued, so a plan whose agent cannot start yet is asked for but not counted.
         */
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

        /**
         * A plan whose build throws while it is queued is logged at error with its plan and ticket ids, and the next
         * plan's build is still queued and counted, so one failure does not block the other approved plans.
         */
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

    /**
     * Turns a ticket run into a DRILL run: it names the drill run and has no ticket.
     */
    private static AgentRun asDrillRun(AgentRun run) {
        run.setKind(AgentRunKind.DRILL);
        run.setTicketId(null);
        run.setDrillRunId(DRILL_RUN_ID);
        return run;
    }

    private static Instant minutesAgo(long minutes) {
        return AT.minus(Duration.ofMinutes(minutes));
    }
}
