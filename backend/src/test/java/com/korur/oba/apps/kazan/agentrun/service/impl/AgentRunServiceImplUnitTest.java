package com.korur.oba.apps.kazan.agentrun.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.lang.reflect.Method;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kazan.agentrun.dto.AgentRunFireClaim;
import com.korur.oba.apps.kazan.agentrun.dto.AgentRunFireText;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.agentrun.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kazan.agentrun.helper.AgentRunTicketText;
import com.korur.oba.apps.kazan.agentrun.properties.AgentRunProperties;
import com.korur.oba.apps.kazan.agentrun.repository.AgentPlanRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.service.AgentWorkflowVersionQueryService;
import com.korur.oba.apps.kazan.agentrun.validator.AgentRunValidator;
import com.korur.oba.apps.kazan.agentrun.validator.AgentWorkflowVersionValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentRunServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String TICKET_KEY = "KZN-7";
    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";
    private static final String SESSION_ID = "session_01AbC";
    private static final String SESSION_URL = "https://claude.ai/code/session_01AbC";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanRepository agentPlanRepository;
    @Mock
    private AgentWorkflowVersionQueryService agentWorkflowVersionQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private TicketService ticketService;
    @Mock
    private CommentService commentService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    private AgentRunServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentRunServiceImpl(agentRunRepository, agentPlanRepository, new AgentRunValidator(loggingService),
                agentWorkflowVersionQueryService,
                new AgentWorkflowVersionValidator(organizationMemberQueryService, loggingService), new AgentRunProperties(), agentRoutineService, ticketQueryService, ticketService, commentService,
                userQueryService, applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    // ---------- fixtures ----------

    private Ticket ticket(TicketStatus status, UUID boardOrganizationId, UUID... assigneeIds) {
        List<TicketAssignee> assignees = new ArrayList<>();
        for (UUID assigneeId : assigneeIds) {
            assignees.add(TicketAssignee.builder().user(User.builder().id(assigneeId).build()).build());
        }
        return Ticket.builder()
                .id(ticketId)
                .key(TICKET_KEY)
                .title(TITLE)
                .description(DESCRIPTION)
                .status(status)
                .board(Board.builder().id(UUID.randomUUID()).organizationId(boardOrganizationId).build())
                .assignees(assignees)
                .build();
    }

    private AgentRun run(AgentRunKind kind, AgentRunState state) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentId)
                .agentOwnerUserId(ownerId)
                .kind(kind)
                .state(state)
                .createdAt(NOW.minus(Duration.ofMinutes(5)))
                .build();
    }

    private User agent() {
        return User.builder()
                .id(agentId)
                .kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).ownerUserId(ownerId).build())
                .build();
    }

    /**
     * Publishes a version of every workflow of the organization.
     */
    private AgentWorkflowVersion workflowsPublished() {
        AgentWorkflowVersion version = AgentWorkflowVersion.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .versionNumber(1)
                .active(true)
                .build();
        when(agentWorkflowVersionQueryService.findActive(eq(organizationId), any(AgentRunKind.class)))
                .thenReturn(Optional.of(version));
        return version;
    }

    private void endsNow(UUID runId, AgentRunState state, String reason, int rows) {
        when(agentRunRepository.end(eq(runId), eq(state), eq(reason), isNull(), eq(AgentRunConstant.OPEN_STATES),
                eq(NOW))).thenReturn(rows);
    }

    private static DataIntegrityViolationException violationOf(String constraintName) {
        return new DataIntegrityViolationException("violation",
                new ConstraintViolationException("violation", new SQLException("duplicate"), constraintName));
    }

    @Nested
    class EnqueuePlan {

        private void fireableAgentOnTodoTicket() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentPlanRepository.existsByTicketIdAndState(ticketId, AgentPlanState.APPROVED)).thenReturn(false);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
        }

        private void planRunsInWindow(long count) {
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    NOW.minus(Duration.ofHours(24)))).thenReturn(count);
        }

        @Test
        void personAssignsFireableAgentToTodoTicket_queuesPlanRunWithTheOwnerAndAsksForItsFire() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(2);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            Optional<AgentRun> result = service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN);

            ArgumentCaptor<AgentRun> saved = ArgumentCaptor.forClass(AgentRun.class);
            verify(agentRunRepository).saveAndFlush(saved.capture());
            AgentRun run = saved.getValue();
            assertThat(result).containsSame(run);
            assertThat(run.getOrganizationId()).isEqualTo(organizationId);
            assertThat(run.getTicketId()).isEqualTo(ticketId);
            assertThat(run.getAgentUserId()).isEqualTo(agentId);
            assertThat(run.getAgentOwnerUserId()).isEqualTo(ownerId);
            assertThat(run.getKind()).isEqualTo(AgentRunKind.PLAN);
            assertThat(run.getState()).isEqualTo(AgentRunState.QUEUED);
            assertThat(run.getFiredAt()).isNull();
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // Only a person starts an agent; an agent's change is skipped before anything is read.
        @Test
        void assignmentByAnAgent_queuesNothingAndReadsNothing() {
            Optional<AgentRun> result = service.enqueuePlan(organizationId, ticketId, agentId, UserKind.AGENT);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentRoutineService, ticketQueryService, agentRunRepository, applicationEventPublisher);
        }

        // A person assignee, or an agent without routine or ACTIVE human owner, never meets the 409 or 429.
        @Test
        void userThatCannotBeFired_queuesNothingAndChecksNoLimit() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());

            Optional<AgentRun> result = service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN);

            assertThat(result).isEmpty();
            verifyNoInteractions(ticketQueryService, agentRunRepository, applicationEventPublisher);
        }

        @ParameterizedTest
        @EnumSource(value = TicketStatus.class, names = "TODO", mode = EnumSource.Mode.EXCLUDE)
        void ticketNotInTodo_queuesNothing(TicketStatus status) {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket(status, organizationId)));

            Optional<AgentRun> result = service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketOfAnotherOrganization_queuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, UUID.randomUUID())));

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketGone_queuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.empty());

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketWithApprovedPlan_queuesNoNewPlanRun() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentPlanRepository.existsByTicketIdAndState(ticketId, AgentPlanState.APPROVED)).thenReturn(true);

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketWithOpenRun_throws409AndQueuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_021");
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    });
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void thirdPlanRunOfTheDay_isStillQueued() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(2);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isPresent();
        }

        @Test
        void fourthPlanRunOfTheDay_throws429WithTheWaitUntilTheOldestLeavesTheWindow() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(3);
            AgentRun oldest = AgentRun.builder()
                    .id(UUID.randomUUID())
                    .ticketId(ticketId)
                    .kind(AgentRunKind.PLAN)
                    .state(AgentRunState.FAILED)
                    .createdAt(NOW.minus(Duration.ofHours(20)))
                    .build();
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, NOW.minus(Duration.ofHours(24)))).thenReturn(Optional.of(oldest));

            assertThatThrownBy(() -> service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN))
                    .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("GEN_API_004");
                        assertThat(exception.getRetryAfter()).isEqualTo(Duration.ofHours(4));
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_PLAN_RUNS_PER_DAY, 3);
                    });
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void capReachedAndOldestAboutToLeave_namesTheShortestWait() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(3);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, NOW.minus(Duration.ofHours(24)))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN))
                    .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) ->
                            assertThat(exception.getRetryAfter()).isEqualTo(AgentRunConstant.MIN_RETRY_AFTER));
        }

        // Two assignments that pass the check at once: the partial unique index refuses the second as the same 409.
        @Test
        void runQueuedInParallel_indexRefusal_throws409() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(0);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenThrow(violationOf(AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT));

            assertThatThrownBy(() -> service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_021"));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void otherIntegrityViolation_isRethrownUnchanged() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(0);
            DataIntegrityViolationException violation = violationOf("ticket_agent_runs_agent_owner_user_id_fk");
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenThrow(violation);

            assertThatThrownBy(() -> service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN))
                    .isSameAs(violation);
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class ClaimNextFire {

        private void slotsAndBudgetFree() {
            when(agentRunRepository.countBusy(agentId, AgentRunState.RUNNING, AgentRunState.QUEUED,
                    RoutineFireStatus.FIRED)).thenReturn(1L);
            when(agentRunRepository.countByAgentUserIdAndFiredAtAfter(agentId, NOW.minus(Duration.ofHours(1))))
                    .thenReturn(19L);
        }

        private void queued(AgentRun... runs) {
            when(agentRunRepository.findUnfiredQueued(organizationId, agentId, AgentRunState.QUEUED))
                    .thenReturn(List.of(runs));
        }

        @Test
        void agentHasNoFreeSlot_claimsNothing() {
            when(agentRunRepository.countBusy(agentId, AgentRunState.RUNNING, AgentRunState.QUEUED,
                    RoutineFireStatus.FIRED)).thenReturn(2L);

            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            assertThat(claim).isEmpty();
            verify(agentRunRepository).lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId);
            verify(agentRunRepository, never()).findUnfiredQueued(any(), any(), any());
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
        }

        @Test
        void routineUsedItsFiresOfTheHour_claimsNothing() {
            when(agentRunRepository.countBusy(agentId, AgentRunState.RUNNING, AgentRunState.QUEUED,
                    RoutineFireStatus.FIRED)).thenReturn(0L);
            when(agentRunRepository.countByAgentUserIdAndFiredAtAfter(agentId, NOW.minus(Duration.ofHours(1))))
                    .thenReturn(20L);

            assertThat(service.claimNextFire(organizationId, agentId)).isEmpty();
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
        }

        @Test
        void nothingQueued_claimsNothing() {
            slotsAndBudgetFree();
            queued();

            assertThat(service.claimNextFire(organizationId, agentId)).isEmpty();
        }

        @Test
        void queuedRunsOfEveryKind_claimsCiFixBeforeFixBeforeBuildBeforePlan() {
            slotsAndBudgetFree();
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun build = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            AgentRun fix = run(AgentRunKind.FIX, AgentRunState.QUEUED);
            AgentRun ciFix = run(AgentRunKind.CI_FIX, AgentRunState.QUEUED);
            queued(plan, build, fix, ciFix);
            workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.IN_REVIEW, organizationId)));
            when(agentRunRepository.claimForFire(ciFix.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            assertThat(claim).map(AgentRunFireClaim::runId).contains(ciFix.getId());
        }

        @Test
        void twoQueuedRunsOfOneKind_claimsTheOlder() {
            slotsAndBudgetFree();
            AgentRun older = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun newer = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(older, newer);
            workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentRunRepository.claimForFire(older.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(older.getId());
        }

        @Test
        void claimedRun_fireTextNamesTheFormatTheRunItsKindAndTheTicketKey() {
            slotsAndBudgetFree();
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(plan);
            workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            AgentRunFireClaim claim = service.claimNextFire(organizationId, agentId).orElseThrow();

            assertThat(JsonUtil.fromJson(claim.fireText(), AgentRunFireText.class))
                    .isEqualTo(new AgentRunFireText(1, plan.getId(), AgentRunKind.PLAN, TICKET_KEY));
            assertThat(claim.fireText()).doesNotContain(TITLE).doesNotContain(DESCRIPTION);
        }

        @Test
        void runWhoseTicketWasDeleted_isCancelledAndTheNextRunIsClaimed() {
            slotsAndBudgetFree();
            AgentRun orphan = run(AgentRunKind.FIX, AgentRunState.QUEUED);
            orphan.setTicketId(null);
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(orphan, plan);
            workflowsPublished();
            endsNow(orphan.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DELETED, 1);
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(plan.getId());
            verify(agentRunRepository, never()).claimForFire(eq(orphan.getId()), any(), any());
            // The orphan was never fired, so it held no slot and asks for no further fire.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void runClaimedByAnotherFireMeanwhile_claimsTheNext() {
            slotsAndBudgetFree();
            AgentRun first = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun second = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(first, second);
            workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId)));
            when(agentRunRepository.claimForFire(first.getId(), AgentRunState.QUEUED, NOW)).thenReturn(0);
            when(agentRunRepository.claimForFire(second.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(second.getId());
        }

        // A fire would start a session that has no workflow to follow, so the run fails before it.
        @Test
        void runWhoseWorkflowIsNotPublished_failsUnfiredReportsItAndTheNextRunIsClaimed() {
            slotsAndBudgetFree();
            AgentRun build = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(plan, build);
            Ticket ticket = ticket(TicketStatus.IN_PROGRESS, organizationId, agentId);
            User agent = agent();
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
            when(agentWorkflowVersionQueryService.findActive(organizationId, AgentRunKind.BUILD))
                    .thenReturn(Optional.empty());
            when(agentWorkflowVersionQueryService.findActive(organizationId, AgentRunKind.PLAN))
                    .thenReturn(Optional.of(AgentWorkflowVersion.builder().id(UUID.randomUUID()).build()));
            endsNow(build.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);
            when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.of(agent));
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(plan.getId());
            verify(agentRunRepository, never()).claimForFire(eq(build.getId()), any(), any());
            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_RESET_ON_FAILURE,
                    TicketStatus.TODO);
            verify(commentService).createAgentComment(agent, ticket, String.format(
                    AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, AgentRunKind.BUILD, "agent-run-build"));
            // The failed run was never fired, so it held no slot and asks for no further fire.
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class RecordFire {

        @Test
        void fired_recordsTheAnswerAndKeepsTheRunQueued() {
            UUID runId = UUID.randomUUID();

            service.recordFire(runId, new RoutineFireResult(RoutineFireStatus.FIRED, 200, SESSION_URL));

            verify(agentRunRepository).recordFire(runId, RoutineFireStatus.FIRED, SESSION_URL, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(ticketService, commentService, applicationEventPublisher);
        }

        // A rate limit or a vendor failure keeps the run QUEUED for the sweeper's refire.
        @ParameterizedTest
        @EnumSource(value = RoutineFireStatus.class, names = {"RATE_LIMITED", "FAILED"})
        void refusedForNow_recordsTheAnswerAndKeepsTheRunQueued(RoutineFireStatus status) {
            UUID runId = UUID.randomUUID();

            service.recordFire(runId, new RoutineFireResult(status, 429, null));

            verify(agentRunRepository).recordFire(runId, status, null, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(ticketService, commentService);
        }

        @Test
        void unauthorized_failsTheRunMovesTheTicketToTodoAndCommentsInTheAgentsName() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            Ticket ticket = ticket(TicketStatus.IN_PROGRESS, organizationId, agentId);
            User agent = agent();
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
            when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.of(agent));

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            verify(agentRunRepository).recordFire(run.getId(), RoutineFireStatus.UNAUTHORIZED, null, NOW);
            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_RESET_ON_FAILURE,
                    TicketStatus.TODO);
            verify(commentService).createAgentComment(agent, ticket,
                    String.format(AgentRunConstant.COMMENT_FIRE_UNAUTHORIZED, AgentRunKind.PLAN));
            // The next run would meet the same refused secret, so nothing else is fired.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void unauthorizedForRunCancelledMeanwhile_keepsTheCancelAndReportsNothing() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 0);

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            verifyNoInteractions(ticketService, commentService, ticketQueryService);
        }

        @Test
        void unauthorizedOnDeletedTicket_failsTheRunWithoutMoveOrComment() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.empty());

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            verifyNoInteractions(ticketService, commentService);
        }

        @Test
        void unauthorizedForDeletedAgent_movesTheTicketButWritesNoComment() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, organizationId)));
            when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.empty());

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_RESET_ON_FAILURE,
                    TicketStatus.TODO);
            verifyNoInteractions(commentService);
        }
    }

    @Nested
    class FailUnfireable {

        @Test
        void agentOrOwnerNoLongerQualifies_failsTheRunMovesTheTicketAndComments() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            Ticket ticket = ticket(TicketStatus.IN_PROGRESS, organizationId, agentId);
            User agent = agent();
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_SKIPPED, 1);
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
            when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.of(agent));

            service.failUnfireable(run.getId());

            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_RESET_ON_FAILURE,
                    TicketStatus.TODO);
            verify(commentService).createAgentComment(agent, ticket,
                    String.format(AgentRunConstant.COMMENT_FIRE_SKIPPED, AgentRunKind.BUILD));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void runMissing_throws404() {
            UUID runId = UUID.randomUUID();
            when(agentRunRepository.findById(runId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.failUnfireable(runId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_022"));
        }
    }

    @Nested
    class Start {

        private AgentRun queuedRun(AgentRunKind kind) {
            AgentRun run = run(kind, AgentRunState.QUEUED);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId)).thenReturn(Optional.of(run));
            return run;
        }

        private void startsAndReloads(AgentRun run, Duration deadline, String title, String description,
                                      String sha256) {
            when(agentRunRepository.start(run.getId(), AgentRunState.QUEUED, AgentRunState.RUNNING, NOW,
                    NOW.plus(deadline), SESSION_ID, SESSION_URL, title, description, sha256)).thenReturn(1);
            AgentRun running = run(run.getKind(), AgentRunState.RUNNING);
            running.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(running));
        }

        @Test
        void queuedRun_recordsTheActiveWorkflowVersionItIsServed() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            AgentWorkflowVersion version = workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(2), TITLE, DESCRIPTION, AgentRunTicketText.sha256(TITLE, DESCRIPTION));

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL);

            verify(agentRunRepository).recordWorkflowVersion(run.getId(), version.getId());
        }

        // The fired run held a slot of its agent; its failure lets the agent's next queued run be fired.
        @Test
        void workflowNotPublished_failsTheRunReportsItAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.FIX);
            run.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            Ticket ticket = ticket(TicketStatus.IN_REVIEW, organizationId, agentId);
            User agent = agent();
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
            when(agentWorkflowVersionQueryService.findActive(organizationId, AgentRunKind.FIX))
                    .thenReturn(Optional.empty());
            endsNow(run.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);
            when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.of(agent));

            assertThatThrownBy(() -> service.start(agent, run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_031");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentWorkflowConstant.FIELD_WORKFLOW, "agent-run-fix");
                    });
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any());
            verify(agentRunRepository, never()).recordWorkflowVersion(any(), any());
            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_RESET_ON_FAILURE,
                    TicketStatus.TODO);
            verify(commentService).createAgentComment(agent, ticket, String.format(
                    AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, AgentRunKind.FIX, "agent-run-fix"));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @Test
        void queuedPlanRun_startsWithTheCurrentTicketTextAndMovesTheTicketToInProgress() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(2), TITLE, DESCRIPTION, AgentRunTicketText.sha256(TITLE, DESCRIPTION));

            AgentRun result = service.start(agent(), run.getId(), SESSION_ID, SESSION_URL);

            assertThat(result.getState()).isEqualTo(AgentRunState.RUNNING);
            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_START,
                    TicketStatus.IN_PROGRESS);
        }

        // A build serves the text the approver read the plan against, never a later edit of the ticket.
        @Test
        void queuedBuildRun_servesTheTextOfTheApprovedPlansRun() {
            AgentRun run = queuedRun(AgentRunKind.BUILD);
            workflowsPublished();
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            AgentRun planRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
            planRun.setServedTitle("Old title");
            planRun.setServedDescription("Old description");
            planRun.setServedSha256(AgentRunTicketText.sha256("Old title", "Old description"));
            when(agentPlanRepository.findById(planId))
                    .thenReturn(Optional.of(AgentPlan.builder().id(planId).runId(planRun.getId()).build()));
            when(agentRunRepository.findById(planRun.getId())).thenReturn(Optional.of(planRun));
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(8), "Old title", "Old description", planRun.getServedSha256());

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL);

            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_START,
                    TicketStatus.IN_PROGRESS);
        }

        @Test
        void queuedFixRun_movesTheTicketOutOfReviewToo() {
            AgentRun run = queuedRun(AgentRunKind.FIX);
            workflowsPublished();
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            AgentRun planRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
            planRun.setServedTitle(TITLE);
            planRun.setServedSha256(AgentRunTicketText.sha256(TITLE, null));
            when(agentPlanRepository.findById(planId))
                    .thenReturn(Optional.of(AgentPlan.builder().id(planId).runId(planRun.getId()).build()));
            when(agentRunRepository.findById(planRun.getId())).thenReturn(Optional.of(planRun));
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.IN_REVIEW, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(3), TITLE, null, planRun.getServedSha256());

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL);

            verify(ticketService).moveForAgentRun(ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_FIX_START,
                    TicketStatus.IN_PROGRESS);
        }

        @Test
        void buildRunWhosePlanTextIsMissing_throwsAndStartsNothing() {
            AgentRun run = queuedRun(AgentRunKind.BUILD);
            workflowsPublished();
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            when(agentPlanRepository.findById(planId)).thenReturn(Optional.empty());
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, organizationId, agentId)));

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOf(IllegalStateException.class);
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any());
            verifyNoInteractions(ticketService);
        }

        @Test
        void runOfAnotherAgent_throws403AndChangesNothing() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setAgentUserId(UUID.randomUUID());

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_SEC_013"));
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(ticketService);
        }

        @Test
        void runOfAnotherOrganization_throws404() {
            UUID runId = UUID.randomUUID();
            when(agentRunRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.start(agent(), runId, SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_022"));
        }

        @Test
        void callerWithoutAgentDetail_throws404WithoutLookup() {
            User person = User.builder().id(agentId).kind(UserKind.HUMAN).build();

            assertThatThrownBy(() -> service.start(person, UUID.randomUUID(), SESSION_ID, SESSION_URL))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(agentRunRepository);
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, names = "QUEUED", mode = EnumSource.Mode.EXCLUDE)
        void runNotQueued_throws409AndChangesNothing(AgentRunState state) {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setState(state);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_022"));
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(ticketService);
        }

        // A scheduled pickup and a refire start the same run: the conditional update lets one through.
        @Test
        void secondStartLosesTheRace_throws409AndMovesNoTicket() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId, agentId)));
            when(agentRunRepository.start(eq(run.getId()), eq(AgentRunState.QUEUED), eq(AgentRunState.RUNNING), eq(NOW),
                    any(), anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(0);
            AgentRun winner = run(AgentRunKind.PLAN, AgentRunState.RUNNING);
            winner.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(winner));

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_022");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_STATE, AgentRunState.RUNNING.name());
                    });
            verifyNoInteractions(ticketService);
        }

        @Test
        void ticketMovedToDone_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.DONE, organizationId, agentId)));
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_023"));
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any());
            verifyNoInteractions(ticketService);
        }

        @Test
        void agentNoLongerAssigned_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(ticketQueryService.findEntityById(ticketId))
                    .thenReturn(Optional.of(ticket(TicketStatus.TODO, organizationId, UUID.randomUUID())));
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_023"));
        }

        // The fired run held a slot of its agent; its cancel lets the agent's next queued run be fired.
        @Test
        void ticketDeletedAfterTheFire_cancelsTheRunAndAsksForTheAgentsNextFire() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.empty());
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL))
                    .isInstanceOf(ConflictException.class);
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // The refusal of a run whose ticket closed must not roll its cancel back.
        @Test
        void start_keepsItsWritesWhenItRefusesWithAConflict() throws NoSuchMethodException {
            Method start = AgentRunServiceImpl.class.getMethod("start", User.class, UUID.class, String.class,
                    String.class);

            Transactional transactional = start.getAnnotation(Transactional.class);

            assertThat(transactional).isNotNull();
            assertThat(transactional.noRollbackFor()).containsExactly(ConflictException.class);
        }
    }

    @Nested
    class Cancel {

        @Test
        void cancelOpenRunsOf_cancelsOnlyTheRunsOfTheRemovedAgents() {
            AgentRun removedAgentsRun = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun otherAgentsRun = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            otherAgentsRun.setAgentUserId(UUID.randomUUID());
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(removedAgentsRun, otherAgentsRun));
            endsNow(removedAgentsRun.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_AGENT_UNASSIGNED, 1);

            service.cancelOpenRunsOf(ticketId, List.of(agentId, UUID.randomUUID()),
                    AgentRunConstant.REASON_AGENT_UNASSIGNED);

            verify(agentRunRepository, never()).end(eq(otherAgentsRun.getId()), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void cancelOpenRuns_runningRun_cancelsItAndAsksForTheAgentsNextFire() {
            AgentRun running = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(running));
            endsNow(running.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DONE, 1);

            service.cancelOpenRuns(ticketId, AgentRunConstant.REASON_TICKET_DONE);

            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @Test
        void cancelOpenRuns_runEndedMeanwhile_keepsThatEndAndAsksForNothing() {
            AgentRun running = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(running));
            endsNow(running.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DELETED, 0);

            service.cancelOpenRuns(ticketId, AgentRunConstant.REASON_TICKET_DELETED);

            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void cancelOpenRuns_noOpenRun_changesNothing() {
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of());

            service.cancelOpenRuns(ticketId, AgentRunConstant.REASON_TICKET_DONE);

            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }
}
