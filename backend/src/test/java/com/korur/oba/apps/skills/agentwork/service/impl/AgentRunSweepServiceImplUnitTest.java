package com.korur.oba.apps.skills.agentwork.service.impl;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.skills.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.skills.agentwork.helper.AgentDutyRunNoticeRequester;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketOrDutyLock;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.skills.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.skills.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.skills.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.skills.agentwork.service.AgentReviewService;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.skills.agentwork.constant.service.AgentRunSweepServiceLogConstant.APPROVED_BUILD_FAILED;
import static com.korur.oba.apps.skills.agentwork.constant.service.AgentRunSweepServiceLogConstant.REVIEW_ASK_FAILED;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.openPullRequest;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.run;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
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
    private AgentReviewService agentReviewService;
    @Mock
    private DutyQueryService dutyQueryService;

    private AgentPullRequestProperties properties;
    private AgentRunSweepServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AgentPullRequestProperties();
        properties.setMaxFiresPerRun(MAX_FIRES_PER_RUN);
        service = new AgentRunSweepServiceImpl(agentRunRepository, agentTicketReader, agentPullRequestRepository, agentPullRequestService,
                properties, agentRunTicketReporter,
                new AgentRunTicketOrDutyLock(agentTicketLock, dutyQueryService), githubClient, applicationEventPublisher,
                new TransactionTemplate(transactionManager), Clock.fixed(AT, ZoneOffset.UTC), loggingService, fileScopeOverlap,
                agentPlanVersionRepository, agentRunService, agentReviewService,
                new AgentDutyRunNoticeRequester(applicationEventPublisher, loggingService));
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
            // Its ticket was told, so no duty notice is asked for.
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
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

        @Test
        @DisplayName("A lost fire of a duty run locks the duty, and no ticket, before its end and asks for a notice")
        void lostFireOfADutyRun_locksTheDutyBeforeTheRunEnds() {
            // Arrange: a duty run whose fires are used up without a start.
            AgentRun dutyRun = forADuty(firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16)));
            when(agentRunRepository.end(dutyRun.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(1);

            // Act: the sweep recovers the fires.
            service.recoverFires();

            // Assert: the duty row is taken first, then the run ends.
            InOrder order = inOrder(dutyQueryService, agentRunRepository);
            order.verify(dutyQueryService).lockDuty(ORGANIZATION_ID, dutyRun.getDutyId());
            order.verify(agentRunRepository).end(dutyRun.getId(), AgentRunState.FAILED,
                    AgentPullRequestConstant.REASON_FIRE_LOST, null, AgentRunConstant.QUEUED_STATES, AT);
            verifyNoInteractions(agentTicketLock);
            // The named person is to be told that the run never started.
            verify(applicationEventPublisher).publishEvent(noticeOf(dutyRun, AgentDutyRunFailure.NEVER_STARTED));
        }

        @Test
        @DisplayName("A lost fire of a duty run that another instance changed first asks for no notice")
        void dutyRunChangedByAnotherInstanceFirst_asksForNoNotice() {
            // Arrange: a duty run whose fires are used up, which another instance changed after the sweep read it.
            AgentRun dutyRun = forADuty(firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16)));
            when(agentRunRepository.end(dutyRun.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST,
                    null, AgentRunConstant.QUEUED_STATES, AT)).thenReturn(0);

            // Act: the sweep recovers the fires.
            int endedRuns = service.recoverFires();

            // Assert: nothing is asked for, neither a notice nor a fire.
            assertEquals(0, endedRuns);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A lost fire of a ticket run locks no duty")
        void lostFireOfATicketRun_locksNoDuty() {
            // Arrange: a build run whose fires are used up without a start.
            firedRun(RoutineFireStatus.FIRED, MAX_FIRES_PER_RUN, minutesAgo(16));

            // Act: the sweep recovers the fires.
            service.recoverFires();

            // Assert: no duty is read or locked.
            verifyNoInteractions(dutyQueryService);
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
            // Its ticket was told, so no duty notice is asked for.
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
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
        @DisplayName("A time-out of a duty run locks the duty, and no ticket, before its end and asks for a notice")
        void timeOutOfADutyRun_locksTheDutyBeforeTheRunEnds() {
            // Arrange: a running duty run past its deadline.
            AgentRun dutyRun = forADuty(overdueRun());
            when(agentRunRepository.end(dutyRun.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT))
                    .thenReturn(1);

            // Act: the sweep ends the overdue runs.
            service.endOverdueRuns();

            // Assert: the duty row is taken first, then the run ends.
            InOrder order = inOrder(dutyQueryService, agentRunRepository);
            order.verify(dutyQueryService).lockDuty(ORGANIZATION_ID, dutyRun.getDutyId());
            order.verify(agentRunRepository).end(dutyRun.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT);
            verifyNoInteractions(agentTicketLock);
            // The named person is to be told that the run timed out.
            verify(applicationEventPublisher).publishEvent(noticeOf(dutyRun, AgentDutyRunFailure.TIMED_OUT));
        }

        @Test
        @DisplayName("An overdue duty run that finished meanwhile asks for no notice")
        void dutyRunFinishedMeanwhile_asksForNoNotice() {
            // Arrange: a duty run past its deadline, which finished after the sweep read it.
            AgentRun dutyRun = forADuty(overdueRun());
            when(agentRunRepository.end(dutyRun.getId(), AgentRunState.TIMED_OUT,
                    AgentPullRequestConstant.REASON_DEADLINE_PASSED, null, AgentRunConstant.OPEN_STATES, AT))
                    .thenReturn(0);

            // Act: the sweep ends the overdue runs.
            int endedRuns = service.endOverdueRuns();

            // Assert: nothing is asked for, neither a notice nor a fire.
            assertEquals(0, endedRuns);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A time-out of a ticket run locks no duty")
        void timeOutOfATicketRun_locksNoDuty() {
            // Arrange: a running build run past its deadline.
            overdueRun();

            // Act: the sweep ends the overdue runs.
            service.endOverdueRuns();

            // Assert: no duty is read or locked.
            verifyNoInteractions(dutyQueryService);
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

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, names = {"QUEUED", "RUNNING"})
        @DisplayName("An open duty run is not cancelled for its missing ticket, because a duty run never has one")
        void openDutyRun_isLeftAloneWithoutReadingATicket(AgentRunState openState) {
            // Arrange: the only open run works for a duty and names no ticket.
            AgentRun dutyRun = run(ORGANIZATION_ID, null, AGENT_USER_ID, AgentRunKind.DUTY, openState);
            when(agentRunRepository.findAllByStateIn(AgentRunConstant.OPEN_STATES)).thenReturn(List.of(dutyRun));

            // Act: the sweep looks for runs whose ticket no longer wants them.
            int cancelledRuns = service.cancelOrphanRuns();

            // Assert
            // No run is counted as cancelled or ended.
            assertEquals(0, cancelledRuns);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            // No ticket is looked up, and the agent's next fire is not asked for.
            verifyNoInteractions(agentTicketReader, applicationEventPublisher);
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
                    ORGANIZATION_ID, false);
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

    @Nested
    @DisplayName("Reading the open agent pull requests on GitHub and following each until its merge")
    class ReconcilePullRequests {

        private final AgentPullRequest first = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
        private final AgentPullRequest second = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
        private final IllegalStateException failure = new IllegalStateException("GitHub unavailable");

        @BeforeEach
        void twoOpenPullRequestsWithGithub() {
            when(agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN))
                    .thenReturn(List.of(first, second));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
        }

        // The follow-up needs the head the read settled, so it comes second.
        @Test
        @DisplayName("Each pull request is followed right after it was read")
        void openPullRequests_areFollowedAfterTheRead() {
            // Act and Assert: the sweep reads both.
            assertEquals(2, service.reconcilePullRequests());

            // Assert: each was followed after its own read.
            InOrder order = inOrder(agentPullRequestService, agentReviewService);
            order.verify(agentPullRequestService).reconcile(first.getId());
            order.verify(agentReviewService).followUpOnMerge(first.getId());
            order.verify(agentPullRequestService).reconcile(second.getId());
            order.verify(agentReviewService).followUpOnMerge(second.getId());
        }

        // The read already succeeded, so a failed follow-up changes neither the count nor the next one.
        @Test
        @DisplayName("A failed follow-up still counts as read and leaves the next one followed")
        void followUpFails_stillCountsAsReadAndFollowsTheNext() {
            // Arrange: following the first pull request fails.
            doThrow(failure).when(agentReviewService).followUpOnMerge(first.getId());

            // Act and Assert: both count as read.
            assertEquals(2, service.reconcilePullRequests());

            // Assert: the second pull request was followed.
            verify(agentReviewService).followUpOnMerge(second.getId());
        }

        // A pull request whose read failed has no settled head to follow.
        @Test
        @DisplayName("A pull request whose read failed is not followed in that sweep")
        void readFails_skipsTheFollowUp() {
            // Arrange: reading the first pull request fails.
            doThrow(failure).when(agentPullRequestService).reconcile(first.getId());

            // Act and Assert: only the second counts as read.
            assertEquals(1, service.reconcilePullRequests());

            // Assert: only the second was followed.
            verify(agentReviewService, never()).followUpOnMerge(first.getId());
            verify(agentReviewService).followUpOnMerge(second.getId());
        }
    }

    @Nested
    @DisplayName("Asking the reviewer agent for the reviews agent pull requests still wait for")
    class AskForMissingReviews {

        /** Each open pull request of an organization with GitHub is handed on, and only the asks made are counted. */
        @Test
        @DisplayName("Each open pull request with GitHub is asked for, and only the asks made count")
        void openPullRequests_asksForEachAndCountsTheAsksMade() {
            // Arrange: two open pull requests, of which only the first gets an ask.
            AgentPullRequest asked = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
            AgentPullRequest notDue = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
            when(agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN))
                    .thenReturn(List.of(asked, notDue));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentReviewService.askForMissingReview(asked)).thenReturn(true);
            when(agentReviewService.askForMissingReview(notDue)).thenReturn(false);

            // Act: the sweep asks for the missing reviews.
            int count = service.askForMissingReviews();

            // Assert: both were handed on, and one ask was counted.
            assertEquals(1, count);
            verify(agentReviewService).askForMissingReview(notDue);
        }

        /** An organization without the GitHub integration cannot be read, so its pull requests are skipped. */
        @Test
        @DisplayName("A pull request of an organization without GitHub is not asked for")
        void githubNotEnabled_asksNothing() {
            // Arrange: one open pull request of an organization without GitHub.
            AgentPullRequest pullRequest = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
            when(agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN))
                    .thenReturn(List.of(pullRequest));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(false);

            // Act: the sweep asks for the missing reviews.
            int count = service.askForMissingReviews();

            // Assert: nothing was asked for.
            assertEquals(0, count);
            verifyNoInteractions(agentReviewService);
        }

        /** A failure for one pull request is logged at error and the next one is still asked for. */
        @Test
        @DisplayName("A failed ask is logged at error and the other pull requests are still asked for")
        void oneAskFails_logsItAtErrorAndAsksForTheOthers() {
            // Arrange: two open pull requests, the first of which fails.
            AgentPullRequest failing = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
            AgentPullRequest asked = openPullRequest(ORGANIZATION_ID, TICKET_ID, UUID.randomUUID());
            when(agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN))
                    .thenReturn(List.of(failing, asked));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            IllegalStateException failure = new IllegalStateException("GitHub unavailable");
            when(agentReviewService.askForMissingReview(failing)).thenThrow(failure);
            when(agentReviewService.askForMissingReview(asked)).thenReturn(true);

            // Act: the sweep asks for the missing reviews.
            int count = service.askForMissingReviews();

            // Assert: the second ask counted, and the failure was logged with its pull request.
            assertEquals(1, count);
            verify(loggingService).error(any(), eq(LogLayer.SERVICE), eq(REVIEW_ASK_FAILED), eq(failure),
                    eq(failing.getId()));
        }
    }

    // Turns the run into one of a duty, which names no ticket.
    private static AgentRun forADuty(AgentRun run) {
        run.setKind(AgentRunKind.DUTY);
        run.setTicketId(null);
        run.setDutyId(UUID.randomUUID());
        return run;
    }

    // What a failed duty run asks for, so that its named person is told.
    private static AgentDutyRunFailedEvent noticeOf(AgentRun dutyRun, AgentDutyRunFailure failure) {
        return new AgentDutyRunFailedEvent(ORGANIZATION_ID, dutyRun.getId(), dutyRun.getDutyId(), AGENT_USER_ID,
                failure);
    }

    private static Instant minutesAgo(long minutes) {
        return AT.minus(Duration.ofMinutes(minutes));
    }
}
