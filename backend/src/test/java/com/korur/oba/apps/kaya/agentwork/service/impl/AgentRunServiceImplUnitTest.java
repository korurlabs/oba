package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.lang.reflect.Method;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireText;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFinishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentPullRequestValidator;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.identity.entity.UserAuditEntry;
import com.korur.oba.apps.kaya.identity.enums.UserAuditAction;
import com.korur.oba.apps.kaya.identity.service.UserAuditRecorder;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;
import com.korur.oba.apps.kaya.plan.service.PlanService;
import com.korur.oba.apps.kaya.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentRunServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String TICKET_KEY = "KZN-7";
    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";
    private static final String SESSION_ID = "session_01AbC";
    private static final String SESSION_URL = "https://claude.ai/code/session_01AbC";
    private static final String RELEASED_REPOSITORY = "korurlabs/sandbox";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private PlanService planService;
    @Mock
    private PlanQueryService planQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private AgentTicketLock agentTicketLock;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentRunMapper agentRunMapper;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private UserAuditRecorder userAuditRecorder;
    @Mock
    private GithubClient githubClient;
    @Mock
    private ObjectProvider<AgentPullRequestService> agentPullRequestServiceProvider;
    @Mock
    private AgentPullRequestService agentPullRequestService;
    @Mock
    private FileScopeOverlap fileScopeOverlap;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private EntityManager entityManager;
    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;
    @Mock
    private RunAgentReader runAgentReader;

    private AgentRunServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID personId = UUID.randomUUID();
    private final Set<UUID> assignees = new HashSet<>();

    @BeforeEach
    void setUp() {
        lenient().when(agentTicketQueryService.isAgentAssigned(any(), any()))
                .thenAnswer((InvocationOnMock invocation) -> assignees.contains(invocation.<UUID>getArgument(1)));
        lenient().when(agentTicketQueryService.findLiveOnBoard(any(), any(), any()))
                .thenAnswer((InvocationOnMock invocation) -> agentTicketQueryService
                        .findLive(invocation.<UUID>getArgument(2))
                        .filter((AgentTicket ticket) -> invocation.<UUID>getArgument(0).equals(ticket.getOrganizationId())
                                && invocation.<UUID>getArgument(1).equals(ticket.getBoardId())));
        service = new AgentRunServiceImpl(agentRunRepository, agentTicketQueryService, agentPlanVersionRepository, agentPlanReader,
                new AgentRunValidator(loggingService), planService, planQueryService, releaseQueryService,
                repositoryQueryService, new AgentRunProperties(), agentRoutineService, agentTicketLock,
                userQueryService, applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC), loggingService,
                agentPullRequestRepository, agentRunMapper, userAccessHelper, agentValidator, userAuditRecorder,
                githubClient, agentPullRequestServiceProvider, fileScopeOverlap, agentRunTicketReporter,
                new AgentPullRequestValidator(loggingService), entityManager, agentRunSessionLinker, runAgentReader);
    }

    // ---------- fixtures ----------

    private AgentTicket ticket(AgentTicketStage status, UUID ticketOrganizationId, UUID... assigneeIds) {
        assignees.addAll(Arrays.asList(assigneeIds));
        return AgentTicket.builder()
                .id(ticketId)
                .key(TICKET_KEY)
                .title(TITLE)
                .description(DESCRIPTION)
                .stage(status)
                .organizationId(ticketOrganizationId)
                .boardId(UUID.randomUUID())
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
     * Lists one active repository, korurlabs/sandbox, whose current release delivers the given workflows.
     */
    private void released(String... workflowPaths) {
        UUID releasedRepositoryId = UUID.randomUUID();
        lenient().when(releaseQueryService.getActiveRepositoryIds(organizationId))
                .thenReturn(List.of(releasedRepositoryId));
        lenient().when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of(
                new RepositoryResponse(releasedRepositoryId, "sandbox", "github.com/" + RELEASED_REPOSITORY, null,
                        RepositoryStatus.ACTIVE, NOW, NOW)));
        List<ReleaseEntry> manifest = new ArrayList<>();
        for (String path : workflowPaths) {
            manifest.add(new ReleaseEntry(path, "a".repeat(64), FileMode.FILE, null, 10, false, UUID.randomUUID(),
                    UUID.randomUUID(), null, null, null));
        }
        lenient().when(releaseQueryService.findLatest(organizationId, releasedRepositoryId)).thenReturn(Optional.of(
                Release.builder().repositoryId(releasedRepositoryId).number(1).manifest(manifest).build()));
    }

    /**
     * Releases every workflow in the organization's active repository.
     */
    private void workflowsPublished() {
        released(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.values().stream().distinct().toArray(String[]::new));
    }

    /**
     * The person's decision that gives a plan the review state; null for an OPEN plan.
     */
    private PlanFeedbackResponse decisionOn(PlanReviewState reviewState, int versionNumber, Instant at) {
        if (reviewState == PlanReviewState.OPEN) {
            return null;
        }
        PlanFeedbackDecision decision = reviewState == PlanReviewState.APPROVED ? PlanFeedbackDecision.APPROVE
                : PlanFeedbackDecision.REQUEST_CHANGES;
        return new PlanFeedbackResponse(UUID.randomUUID(), versionNumber,
                new PlanReferenceResponse(personId, "Ada Lovelace"), decision, null, null, null, null, at, null, null);
    }

    private User person() {
        return User.builder().id(personId).kind(UserKind.HUMAN).build();
    }

    private AgentPlanVersionView approvedView(UUID planId) {
        return new AgentPlanVersionView(AgentPlanVersion.builder().id(planId).ticketId(ticketId).build(),
                "1. Add the export.", "a".repeat(64), PlanReviewState.APPROVED, null, List.of());
    }

    /**
     * Makes the agent guard refuse the caller, as it does for an agent.
     */
    private ForbiddenException refusedAsAgent(User caller) {
        ForbiddenException refused = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
        doThrow(refused).when(agentValidator).ensureCallerIsNotAgent(caller, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        return refused;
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
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(false);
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
            verifyNoInteractions(agentRoutineService, agentTicketLock, agentRunRepository, applicationEventPublisher);
        }

        // A person assignee, or an agent without routine or ACTIVE human owner, never meets the 409 or 429.
        @Test
        void userThatCannotBeFired_queuesNothingAndChecksNoLimit() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());

            Optional<AgentRun> result = service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentTicketLock, agentRunRepository, applicationEventPublisher);
        }

        @ParameterizedTest
        @EnumSource(value = AgentTicketStage.class, names = "TODO", mode = EnumSource.Mode.EXCLUDE)
        void ticketNotInTodo_queuesNothing(AgentTicketStage status) {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket(status, organizationId)));

            Optional<AgentRun> result = service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketOfAnotherOrganization_queuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, UUID.randomUUID())));

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketGone_queuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.empty());

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketWithApprovedPlan_queuesNoNewPlanRun() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(true);

            assertThat(service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        @Test
        void ticketWithOpenRun_throws409AndQueuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_016");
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
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_016"));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void otherIntegrityViolation_isRethrownUnchanged() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(0);
            DataIntegrityViolationException violation = violationOf("agent_runs_agent_owner_user_id_fk");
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
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_REVIEW, organizationId)));
            when(agentRunRepository.claimForFire(ciFix.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);
            when(agentPullRequestServiceProvider.getObject()).thenReturn(agentPullRequestService);

            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            assertThat(claim).map(AgentRunFireClaim::runId).contains(ciFix.getId());
            verify(agentPullRequestService).holdBeforeFire(ciFix);
        }

        // The head of the fix run's pull request moved and the new head holds the run, so the next run fires.
        @Test
        void fixRunHeldBeforeItsFire_isNotClaimedAndTheNextRunIsClaimed() {
            slotsAndBudgetFree();
            AgentRun ciFix = run(AgentRunKind.CI_FIX, AgentRunState.QUEUED);
            AgentRun build = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            queued(build, ciFix);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_REVIEW, organizationId)));
            when(agentPullRequestServiceProvider.getObject()).thenReturn(agentPullRequestService);
            when(agentPullRequestService.holdBeforeFire(ciFix)).thenReturn(true);
            when(agentRunRepository.claimForFire(build.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            assertThat(claim).map(AgentRunFireClaim::runId).contains(build.getId());
            verify(agentRunRepository, never()).claimForFire(ciFix.getId(), AgentRunState.QUEUED, NOW);
        }

        // Only a fix run builds on a pull request's head, so a plan or build run is fired without a GitHub read.
        @Test
        void buildRun_isClaimedWithoutAHeadCheck() {
            slotsAndBudgetFree();
            AgentRun build = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            queued(build);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId)));
            when(agentRunRepository.claimForFire(build.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(build.getId());
            verifyNoInteractions(agentPullRequestServiceProvider);
        }

        @Test
        void twoQueuedRunsOfOneKind_claimsTheOlder() {
            slotsAndBudgetFree();
            AgentRun older = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun newer = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(older, newer);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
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
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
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
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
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
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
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
            AgentTicket ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            released(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(AgentRunKind.PLAN));
            endsNow(build.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(plan.getId());
            verify(agentRunRepository, never()).claimForFire(eq(build.getId()), any(), any());
            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).end(eq(build.getId()), eq(AgentRunState.FAILED),
                    eq(AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED), isNull(), any(), any());
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId, String.format(
                    AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, AgentRunKind.BUILD,
                    ".agents/workflows/agent-run-build.md"));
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
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        // A rate limit or a vendor failure keeps the run QUEUED for the sweeper's refire.
        @ParameterizedTest
        @EnumSource(value = RoutineFireStatus.class, names = {"RATE_LIMITED", "FAILED"})
        void refusedForNow_recordsTheAnswerAndKeepsTheRunQueued(RoutineFireStatus status) {
            UUID runId = UUID.randomUUID();

            service.recordFire(runId, new RoutineFireResult(status, 429, null));

            verify(agentRunRepository).recordFire(runId, status, null, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void unauthorized_failsTheRunMovesTheTicketToTodoAndCommentsInTheAgentsName() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentTicket ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            // The end writes the ticket, so its row is taken before the record takes the run row.
            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).recordFire(run.getId(), RoutineFireStatus.UNAUTHORIZED, null, NOW);
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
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

            // The ticket row is locked before the end is tried, but the ticket is neither read nor written.
            verify(agentTicketQueryService, never()).findLive(any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void unauthorizedOnDeletedTicket_failsTheRunWithoutMoveOrComment() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.empty());

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void unauthorizedForDeletedAgent_movesTheTicketAndLeavesTheMissingAgentToTheReporter() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId)));

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null));

            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_FIRE_UNAUTHORIZED, AgentRunKind.PLAN));
        }
    }

    @Nested
    class FailUnfireable {

        @Test
        void agentOrOwnerNoLongerQualifies_failsTheRunMovesTheTicketAndComments() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            AgentTicket ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_SKIPPED, 1);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));

            service.failUnfireable(run.getId());

            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).end(eq(run.getId()), eq(AgentRunState.FAILED),
                    eq(AgentRunConstant.REASON_FIRE_SKIPPED), isNull(), any(), any());
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_FIRE_SKIPPED, AgentRunKind.BUILD));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void runMissing_throws404() {
            UUID runId = UUID.randomUUID();
            when(agentRunRepository.findById(runId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.failUnfireable(runId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
        }
    }

    @Nested
    class Start {

        private AgentRun queuedRun(AgentRunKind kind) {
            AgentRun run = run(kind, AgentRunState.QUEUED);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId)).thenReturn(Optional.of(run));
            // A refusal before the locks never reaches the ticket lock.
            lenient().when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            return run;
        }

        private void startsAndReloads(AgentRun run, Duration deadline, String title, String description,
                                      String sha256) {
            when(agentRunRepository.start(run.getId(), AgentRunState.QUEUED, AgentRunState.RUNNING, NOW,
                    NOW.plus(deadline), SESSION_ID, SESSION_URL, title, description, sha256, null)).thenReturn(1);
            AgentRun running = run(run.getKind(), AgentRunState.RUNNING);
            running.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(running));
        }

        // A build works in the repository its plan names, so another repository's release does not count.
        @Test
        void buildRunWhosePlanRepositoryHasNoReleasedWorkflow_failsAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.BUILD);
            workflowsPublished();
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(
                    AgentPlanVersion.builder().id(planId).repositoryFullName("korurlabs/unlisted").build()));
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            endsNow(run.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_026"));
            verify(releaseQueryService, never()).findLatest(any(), any());
        }

        // The fired run held a slot of its agent; its failure lets the agent's next queued run be fired.
        @Test
        void workflowNotPublished_failsTheRunReportsItAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.FIX);
            run.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            AgentTicket ticket = ticket(AgentTicketStage.IN_REVIEW, organizationId, agentId);
            User agent = agent();
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            released(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(AgentRunKind.PLAN),
                    AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(AgentRunKind.BUILD));
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(
                    AgentPlanVersion.builder().id(planId).repositoryFullName(RELEASED_REPOSITORY).build()));
            endsNow(run.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);

            assertThatThrownBy(() -> service.start(agent, run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_026");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentWorkflowConstant.FIELD_WORKFLOW, "agent-run-fix");
                    });
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId, String.format(
                    AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, AgentRunKind.FIX,
                    ".agents/workflows/agent-run-fix.md"));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @Test
        void queuedPlanRun_startsWithTheCurrentTicketTextAndMovesTheTicketToInProgress() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(2), TITLE, DESCRIPTION, AgentRunTicketText.sha256(TITLE, DESCRIPTION));

            AgentRun result = service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            assertThat(result.getState()).isEqualTo(AgentRunState.RUNNING);
            verify(agentRunTicketReporter).move(organizationId, ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_START,
                    AgentTicketStage.IN_PROGRESS);
        }

        // The fire lock, then the ticket row, then the run row: the order a fire claim and a ticket update keep.
        @Test
        void queuedRun_locksTheAgentThenTheTicketThenStartsTheRun() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(2), TITLE, DESCRIPTION, AgentRunTicketText.sha256(TITLE, DESCRIPTION));

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            InOrder order = inOrder(agentRunRepository, agentTicketLock, releaseQueryService);
            order.verify(agentRunRepository).lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).countByAgentUserIdAndState(agentId, AgentRunState.RUNNING);
            order.verify(releaseQueryService).getActiveRepositoryIds(organizationId);
            order.verify(agentRunRepository).start(eq(run.getId()), eq(AgentRunState.QUEUED),
                    eq(AgentRunState.RUNNING), eq(NOW), any(), eq(SESSION_ID), eq(SESSION_URL), eq(TITLE),
                    eq(DESCRIPTION), anyString(), any());
        }

        @Test
        void acceptedStart_writesTheStartOnTheAgentsAuditTrail() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(2), TITLE, DESCRIPTION, AgentRunTicketText.sha256(TITLE, DESCRIPTION));
            AgentRun running = agentRunRepository.findById(run.getId()).orElseThrow();
            running.setSessionId(SESSION_ID);
            running.setSessionUrl(SESSION_URL);

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            ArgumentCaptor<UserAuditEntry> entry = ArgumentCaptor.forClass(UserAuditEntry.class);
            verify(userAuditRecorder).record(entry.capture());
            assertThat(entry.getValue().getAction()).isEqualTo(UserAuditAction.AGENT_RUN_STARTED);
            assertThat(entry.getValue().getUser().getId()).isEqualTo(agentId);
            assertThat(entry.getValue().getActorId()).isEqualTo(agentId);
            assertThat(entry.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(entry.getValue().getDetails())
                    .containsEntry(AgentRunConstant.FIELD_RUN_ID, run.getId().toString())
                    .containsEntry(AgentRunConstant.FIELD_SESSION_ID, SESSION_ID)
                    .containsEntry(AgentRunConstant.FIELD_SESSION_URL, SESSION_URL);
        }

        // Only RUNNING runs count, so the fired run being started never counts against itself.
        @Test
        void agentRunningAsManyRunsAsItMay_throws409AndLeavesTheRunQueued() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            when(agentRunRepository.countByAgentUserIdAndState(agentId, AgentRunState.RUNNING))
                    .thenReturn((long) new AgentRunProperties().getMaxBusyRunsPerAgent());

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_020"));
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, userAuditRecorder, releaseQueryService);
        }

        @Test
        void ticketRowGoneWhenLocked_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(false);
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_018"));
            verify(agentTicketQueryService, never()).findLive(ticketId);
            verifyNoInteractions(agentRunTicketReporter, userAuditRecorder);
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
            when(agentPlanVersionRepository.findById(planId))
                    .thenReturn(Optional.of(AgentPlanVersion.builder().id(planId).runId(planRun.getId())
                            .repositoryFullName(RELEASED_REPOSITORY).build()));
            when(agentRunRepository.findById(planRun.getId())).thenReturn(Optional.of(planRun));
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(8), "Old title", "Old description", planRun.getServedSha256());

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            verify(agentRunTicketReporter).move(organizationId, ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_START,
                    AgentTicketStage.IN_PROGRESS);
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
            when(agentPlanVersionRepository.findById(planId))
                    .thenReturn(Optional.of(AgentPlanVersion.builder().id(planId).runId(planRun.getId())
                            .repositoryFullName(RELEASED_REPOSITORY).build()));
            when(agentRunRepository.findById(planRun.getId())).thenReturn(Optional.of(planRun));
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_REVIEW, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(3), TITLE, null, planRun.getServedSha256());

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            verify(agentRunTicketReporter).move(organizationId, ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_FIX_START,
                    AgentTicketStage.IN_PROGRESS);
        }

        @Test
        void buildRunWhosePlanTextIsMissing_throwsAndStartsNothing() {
            AgentRun run = queuedRun(AgentRunKind.BUILD);
            workflowsPublished();
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            UUID goneRunId = UUID.randomUUID();
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(AgentPlanVersion.builder()
                    .id(planId).runId(goneRunId).repositoryFullName(RELEASED_REPOSITORY).build()));
            when(agentRunRepository.findById(goneRunId)).thenReturn(Optional.empty());
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOf(IllegalStateException.class);
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void runOfAnotherAgent_throws403AndChangesNothing() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setAgentUserId(UUID.randomUUID());

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_001"));
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void runOfAnotherOrganization_throws404() {
            UUID runId = UUID.randomUUID();
            when(agentRunRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.start(agent(), runId, SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
        }

        @Test
        void callerWithoutAgentDetail_throws404WithoutLookup() {
            User person = User.builder().id(agentId).kind(UserKind.HUMAN).build();

            assertThatThrownBy(() -> service.start(person, UUID.randomUUID(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(agentRunRepository);
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, names = "QUEUED", mode = EnumSource.Mode.EXCLUDE)
        void runNotQueued_throws409AndChangesNothing(AgentRunState state) {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setState(state);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_017"));
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        // A scheduled pickup and a refire start the same run: the conditional update lets one through.
        @Test
        void secondStartLosesTheRace_throws409AndMovesNoTicket() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            when(agentRunRepository.start(eq(run.getId()), eq(AgentRunState.QUEUED), eq(AgentRunState.RUNNING), eq(NOW),
                    any(), anyString(), anyString(), anyString(), anyString(), anyString(), any())).thenReturn(0);
            AgentRun winner = run(AgentRunKind.PLAN, AgentRunState.RUNNING);
            winner.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(winner));

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_017");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_STATE, AgentRunState.RUNNING.name());
                    });
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void ticketMovedToDone_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.DONE, organizationId, agentId)));
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_018"));
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void agentNoLongerAssigned_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, UUID.randomUUID())));
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_018"));
        }

        // The fired run held a slot of its agent; its cancel lets the agent's next queued run be fired.
        @Test
        void ticketDeletedAfterTheFire_cancelsTheRunAndAsksForTheAgentsNextFire() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.empty());
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOf(ConflictException.class);
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // The refusal of a run whose ticket closed must not roll its cancel back.
        @Test
        void start_keepsItsWritesWhenItRefusesWithAConflict() throws NoSuchMethodException {
            Method start = AgentRunServiceImpl.class.getMethod("start", User.class, UUID.class, String.class,
                    String.class, Integer.class);

            Transactional transactional = start.getAnnotation(Transactional.class);

            assertThat(transactional).isNotNull();
            assertThat(transactional.noRollbackFor()).containsExactly(ConflictException.class);
        }
    }

    @Nested
    class Finish {

        private static final String PLAN_REPOSITORY = "korurlabs/sandbox";
        private static final String GITHUB_REPOSITORY = "korurlabs/Sandbox";
        private static final int NUMBER = 42;
        private static final String PULL_REQUEST_URL = "https://github.com/korurlabs/sandbox/pull/42";
        private static final String GITHUB_URL = "https://github.com/korurlabs/Sandbox/pull/42";
        private static final String BRANCH = AgentRunConstant.BRANCH_PREFIX + "kzn-7";
        private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
        private static final String AUTHOR_LOGIN = "kazan-agent";

        private final UUID planId = UUID.randomUUID();

        private AgentRun runningBuild() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            run.setPlanId(planId);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(
                    AgentPlanVersion.builder().id(planId).repositoryFullName(PLAN_REPOSITORY).build()));
            return run;
        }

        private void githubListsTheRepository() {
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);
            when(githubClient.listRepositories()).thenReturn(List.of(
                    new GithubRepositoryPayload(1L, "korurlabs/other", false),
                    new GithubRepositoryPayload(2L, GITHUB_REPOSITORY, false)));
        }

        private void githubHasThePullRequestFrom(String headBranch) {
            githubHasThePullRequest(headBranch, GITHUB_REPOSITORY);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
        }

        private void githubHasThePullRequest(String headBranch, String headRepository) {
            githubListsTheRepository();
            when(githubClient.getPullRequest(GITHUB_REPOSITORY, NUMBER)).thenReturn(Optional.of(
                    new GithubPullRequestPayload(NUMBER, TITLE, GithubPullRequestState.OPEN, AUTHOR_LOGIN, NOW,
                            GITHUB_URL, headBranch, "main", HEAD_SHA, headRepository, null)));
        }

        private void assertNothingStoredAndRunNotEnded() {
            verify(agentPullRequestRepository, never()).saveAndFlush(any());
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void finish_buildRunWithPullRequestOfItsBranch_linksThePullRequestAsGithubSpellsTheRepository() {
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom(BRANCH);
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.SUCCEEDED, planId, null, null, false, null, run.getCreatedAt(), null, null, NOW, null, null);
            when(agentRunMapper.toResponse(run, null, null)).thenReturn(response);

            AgentRunResponse result = service.finish(agent(), run.getId(),
                    new AgentRunFinishRequest(PULL_REQUEST_URL));

            assertThat(result).isEqualTo(response);
            ArgumentCaptor<AgentPullRequest> stored = ArgumentCaptor.forClass(AgentPullRequest.class);
            InOrder order = inOrder(githubClient, agentTicketLock, agentPullRequestRepository, agentRunRepository);
            order.verify(githubClient).getPullRequest(GITHUB_REPOSITORY, NUMBER);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentPullRequestRepository).saveAndFlush(stored.capture());
            order.verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW);
            AgentPullRequest linked = stored.getValue();
            assertThat(linked.getOrganizationId()).isEqualTo(organizationId);
            assertThat(linked.getTicketId()).isEqualTo(ticketId);
            assertThat(linked.getPlanId()).isEqualTo(planId);
            assertThat(linked.getAgentRunId()).isEqualTo(run.getId());
            assertThat(linked.getRepositoryFullName()).isEqualTo(GITHUB_REPOSITORY);
            assertThat(linked.getNumber()).isEqualTo(NUMBER);
            assertThat(linked.getUrl()).isEqualTo(GITHUB_URL);
            assertThat(linked.getHeadBranch()).isEqualTo(BRANCH);
            assertThat(linked.getHeadSha()).isEqualTo(HEAD_SHA);
            assertThat(linked.getAuthorLogin()).isEqualTo(AUTHOR_LOGIN);
            assertThat(linked.getState()).isEqualTo(AgentPullRequestState.OPEN);
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // A number of ten digits or more would overflow the int it is parsed into, so the URL pattern refuses it
        // as a malformed URL before the parse, and GitHub is never asked.
        @ParameterizedTest
        @ValueSource(strings = {"https://github.com/korurlabs/sandbox/pull/1000000000",
                "https://github.com/korurlabs/sandbox/pull/2147483648",
                "https://github.com/korurlabs/sandbox/pull/99999999999999999999"})
        void finish_pullRequestNumberBeyondNineDigits_throwsValidationAndReadsNoGithub(String pullRequestUrl) {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            run.setPlanId(planId);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(pullRequestUrl)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_003"));
            verifyNoInteractions(githubClient);
            assertNothingStoredAndRunNotEnded();
        }

        @Test
        void finish_organizationDoesNotOwnTheGithubIntegration_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_040"));
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            assertNothingStoredAndRunNotEnded();
        }

        @Test
        void finish_repositoryOutsideTheGithubOrganization_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);
            when(githubClient.listRepositories())
                    .thenReturn(List.of(new GithubRepositoryPayload(1L, "korurlabs/other", false)));

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_041"));
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            assertNothingStoredAndRunNotEnded();
        }

        @Test
        void finish_pullRequestFromAnotherBranch_throwsValidationAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom("feature/made-by-hand");

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_005"));
            assertNothingStoredAndRunNotEnded();
        }

        // Anyone who can read the repository can fork it and push a branch with the run's name.
        @Test
        void finish_pullRequestFromAForkWithTheRunsBranchName_throwsForbiddenAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequest(BRANCH, "outsider/sandbox");

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_002"));
            assertNothingStoredAndRunNotEnded();
        }

        // GitHub answers a null head repository once the fork the pull request came from is deleted.
        @Test
        void finish_pullRequestWithoutHeadRepository_throwsForbiddenAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequest(BRANCH, null);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_002"));
            assertNothingStoredAndRunNotEnded();
        }

        @Test
        void finish_githubUnreachable_rethrowsTheGithubErrorAndStoresNothing() {
            AgentRun run = runningBuild();
            githubListsTheRepository();
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubClient.getPullRequest(GITHUB_REPOSITORY, NUMBER)).thenThrow(failure);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isSameAs(failure);
            assertNothingStoredAndRunNotEnded();
        }

        private void githubHasThePullRequestIn(GithubPullRequestState state) {
            githubListsTheRepository();
            when(githubClient.getPullRequest(GITHUB_REPOSITORY, NUMBER)).thenReturn(Optional.of(
                    new GithubPullRequestPayload(NUMBER, TITLE, state, AUTHOR_LOGIN, NOW, GITHUB_URL, BRANCH, "main",
                            HEAD_SHA, GITHUB_REPOSITORY, null)));
        }

        // A merged pull request leaves the ticket IN_PROGRESS with nothing to review or watch.
        @Test
        void finish_pullRequestMerged_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequestIn(GithubPullRequestState.MERGED);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_013");
                        assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_STATE, "MERGED");
                    });
            assertNothingStoredAndRunNotEnded();
            verify(agentTicketLock, never()).lock(any(), any());
        }

        @Test
        void finish_pullRequestClosed_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequestIn(GithubPullRequestState.CLOSED);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_013");
                        assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_STATE, "CLOSED");
                    });
            assertNothingStoredAndRunNotEnded();
        }

        // GitHub counts a draft as open; the session may open its pull request as a draft.
        @Test
        void finish_draftPullRequest_linksItAsOpen() {
            AgentRun run = runningBuild();
            githubHasThePullRequestIn(GithubPullRequestState.DRAFT);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            when(agentRunMapper.toResponse(run, null, null)).thenReturn(new AgentRunResponse(run.getId(), ticketId,
                    agentId, null, AgentRunKind.BUILD, AgentRunState.SUCCEEDED, planId, null, null, false, null,
                    run.getCreatedAt(), null, null, NOW, null, null));

            service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL));

            ArgumentCaptor<AgentPullRequest> stored = ArgumentCaptor.forClass(AgentPullRequest.class);
            verify(agentPullRequestRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getState()).isEqualTo(AgentPullRequestState.OPEN);
        }

        @Test
        void finish_pullRequestGithubDoesNotKnow_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            githubListsTheRepository();
            when(githubClient.getPullRequest(GITHUB_REPOSITORY, NUMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_042"));
            assertNothingStoredAndRunNotEnded();
        }

        @Test
        void finish_pullRequestLinkedAlready_throwsConflictAndDoesNotEndTheRun() {
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom(BRANCH);
            when(agentPullRequestRepository.saveAndFlush(any(AgentPullRequest.class)))
                    .thenThrow(violationOf("agent_pull_requests_repository_full_name_number_uk"));

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_025"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
        }
    }

    @Nested
    class Fail {

        private static final String REASON = "VERIFICATION_FAILED";
        private static final String DETAIL = "mvn verify still fails after three fix attempts";

        private AgentRun runningRunOf(UUID agentUserId) {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            run.setAgentUserId(agentUserId);
            run.setSessionUrl(SESSION_URL);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            return run;
        }

        private void endsAsFailed(AgentRun run, int rows) {
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.FAILED, REASON, DETAIL,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(rows);
        }

        @Test
        void fail_runningRun_endsItFailedMovesTheTicketBackAndCommentsInTheAgentsName() {
            User agent = agent();
            AgentRun run = runningRunOf(agentId);
            endsAsFailed(run, 1);
            AgentTicket ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.FAILED, null, SESSION_URL, null, false, REASON, run.getCreatedAt(), null, null, NOW, null, null);
            when(agentRunMapper.toResponse(run, null, null)).thenReturn(response);

            AgentRunResponse result = service.fail(agent, run.getId(), new AgentRunFailRequest(REASON, DETAIL));

            assertThat(result).isEqualTo(response);
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_RUN_FAILED, AgentRunKind.BUILD, REASON, SESSION_URL));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // One agent's session must never end another agent's run.
        @Test
        void fail_runOfAnotherAgent_throwsForbiddenAndEndsNothing() {
            AgentRun run = runningRunOf(UUID.randomUUID());

            assertThatThrownBy(() -> service.fail(agent(), run.getId(), new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_001"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        @Test
        void fail_callerIsAPerson_throwsNotFoundAndReadsNoRun() {
            assertThatThrownBy(() -> service.fail(person(), UUID.randomUUID(),
                    new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
            verifyNoInteractions(agentRunRepository, agentRunTicketReporter);
        }

        @Test
        void fail_queuedRun_throwsConflictAndEndsNothing() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.fail(agent(), run.getId(), new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        // A person's cancel can end the run between the read and the end; that end stands.
        @Test
        void fail_runEndedMeanwhile_throwsConflictAndReportsNothing() {
            AgentRun run = runningRunOf(agentId);
            endsAsFailed(run, 0);
            AgentRun cancelled = run(AgentRunKind.BUILD, AgentRunState.CANCELLED);
            cancelled.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(cancelled));

            assertThatThrownBy(() -> service.fail(agent(), run.getId(), new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019"));
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        // A fail writes the ticket after the run; a ticket change that cancels runs takes the ticket row
        // first, so a fail that ended the run before taking that row would deadlock with it.
        @Test
        void fail_runningRun_locksTheTicketRowBeforeEndingTheRunAndMovingTheTicket() {
            User agent = agent();
            AgentRun run = runningRunOf(agentId);
            endsAsFailed(run, 1);
            when(agentTicketQueryService.findLive(ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            when(agentRunMapper.toResponse(run, null, null)).thenReturn(new AgentRunResponse(run.getId(), ticketId,
                    agentId, null, AgentRunKind.BUILD, AgentRunState.FAILED, null, SESSION_URL, null, false, REASON,
                    run.getCreatedAt(), null, null, NOW, null, null));

            service.fail(agent, run.getId(), new AgentRunFailRequest(REASON, DETAIL));

            InOrder order = inOrder(agentTicketLock, agentRunRepository, agentRunTicketReporter);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.FAILED, REASON, DETAIL,
                    AgentRunConstant.RUNNING_STATES, NOW);
            order.verify(agentRunTicketReporter).reportEnd(eq(organizationId), eq(agentId), eq(ticketId), anyString());
        }
    }

    @Nested
    class Retry {

        private static final String HELD_HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
        private static final String HELD_PATH = ".claude/settings.json";

        private final UUID planId = UUID.randomUUID();

        private AgentTicket ticketWith(AgentTicketStage status, UUID... assigneeIds) {
            AgentTicket ticket = ticket(status, organizationId, assigneeIds);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            return ticket;
        }

        private AgentRun lastRun(AgentRunKind kind, AgentRunState state) {
            AgentRun last = run(kind, state);
            last.setPlanId(kind == AgentRunKind.PLAN ? null : planId);
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(Optional.of(last));
            return last;
        }

        private void noOpenRun() {
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
        }

        private void planApproved() {
            when(agentPlanReader.findApproved(planId)).thenReturn(Optional.of(approvedView(planId)));
        }

        private void ownerFires() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
        }

        private void storesTheRun() {
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));
        }

        private AgentRun queuedRun() {
            ArgumentCaptor<AgentRun> stored = ArgumentCaptor.forClass(AgentRun.class);
            verify(agentRunRepository).saveAndFlush(stored.capture());
            return stored.getValue();
        }

        // A build after a failure works on the plan a person approved, never without one.
        @Test
        void retry_failedBuildRun_queuesABuildOnTheSameApprovedPlanAndAsksForAFire() {
            User person = person();
            AgentTicket ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            noOpenRun();
            planApproved();
            ownerFires();
            storesTheRun();

            service.retry(person, organizationId, ticket.getBoardId(), ticketId);

            AgentRun queued = queuedRun();
            assertThat(queued.getKind()).isEqualTo(AgentRunKind.BUILD);
            assertThat(queued.getState()).isEqualTo(AgentRunState.QUEUED);
            assertThat(queued.getPlanId()).isEqualTo(planId);
            assertThat(queued.getOrganizationId()).isEqualTo(organizationId);
            assertThat(queued.getTicketId()).isEqualTo(ticketId);
            assertThat(queued.getAgentUserId()).isEqualTo(agentId);
            assertThat(queued.getAgentOwnerUserId()).isEqualTo(ownerId);
            verify(agentValidator).ensureCallerIsNotAgent(person, AgentConstant.ACTION_AGENT_RUN_CONTROL);
            verify(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
            verify(agentPullRequestRepository, never()).resetCiRounds(any(), any(), any());
            verify(agentRunRepository, never()).countByTicketIdAndKindAndCreatedAtAfter(any(), any(), any());
        }

        private void openPullRequestHolds(AgentRunKind kind) {
            when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(AgentPullRequest.builder().ticketId(ticketId).heldRunKind(kind).build()));
        }

        // A person who read the diff releases the held run with Retry; the hold's release queues it, so the
        // retry stores nothing itself and gives no CI rounds back.
        @Test
        void retry_openPullRequestHoldsARun_releasesItThroughTheHoldAndQueuesNothingElse() {
            User person = person();
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            openPullRequestHolds(AgentRunKind.CI_FIX);
            AgentRun released = run(AgentRunKind.CI_FIX, AgentRunState.QUEUED);
            when(agentPullRequestServiceProvider.getObject()).thenReturn(agentPullRequestService);
            when(agentPullRequestService.releaseHeldRun(person, organizationId, ticketId)).thenReturn(released);
            AgentRunResponse response = new AgentRunResponse(released.getId(), ticketId, agentId, null, AgentRunKind.CI_FIX,
                    AgentRunState.QUEUED, null, null, null, false, null, released.getCreatedAt(), null, null, null, null, null);
            when(agentRunMapper.toResponse(released, null, null)).thenReturn(response);

            AgentRunResponse result = service.retry(person, organizationId, ticket.getBoardId(), ticketId);

            assertThat(result).isSameAs(response);
            verifyNoInteractions(userAccessHelper);
            verify(agentRunRepository, never()).findFirstByTicketIdOrderByCreatedAtDesc(any());
            verify(agentRunRepository, never()).saveAndFlush(any());
            verify(agentPullRequestRepository, never()).resetCiRounds(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        // A DONE ticket is a person's decision that the work is over, so a hold left on it is not released,
        // neither before the locks nor under them.
        @Test
        void retry_doneTicketWhosePullRequestHoldsARun_throwsConflictAndReleasesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.DONE, agentId);
            AgentPullRequest held = AgentPullRequest.builder().id(UUID.randomUUID()).ticketId(ticketId)
                    .state(AgentPullRequestState.OPEN).heldRunKind(AgentRunKind.FIX).build();
            when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(held));
            when(agentPullRequestRepository.findByIdForUpdate(held.getId())).thenReturn(Optional.of(held));
            lastRun(AgentRunKind.FIX, AgentRunState.SUCCEEDED);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            noOpenRun();

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_023"));
            verifyNoInteractions(agentPullRequestServiceProvider);
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        @Test
        void retry_neitherAdminNorOwnerOfTheRunsAgent_throwsForbiddenAndQueuesNothing() {
            User person = person();
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));

            assertThatThrownBy(() -> service.retry(person, organizationId, ticket.getBoardId(), ticketId))
                    .isSameAs(refused);
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(agentTicketLock, applicationEventPublisher);
        }

        @Test
        void retry_ticketOfAnotherOrganization_throwsNotFoundBeforeTheAccessCheck() {
            User person = person();
            AgentTicket foreign = ticket(AgentTicketStage.IN_REVIEW, UUID.randomUUID(), agentId);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(foreign));

            assertThatThrownBy(() -> service.retry(person, organizationId, foreign.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_039"));
            verifyNoInteractions(userAccessHelper, agentTicketLock, applicationEventPublisher);
        }

        // A run spends its owner's session usage, so only a person starts one again.
        @Test
        void retry_byAnAgent_throwsForbiddenAndQueuesNothing() {
            User agent = agent();
            ForbiddenException refused = refusedAsAgent(agent);

            assertThatThrownBy(() -> service.retry(agent, organizationId, UUID.randomUUID(), ticketId))
                    .isSameAs(refused);
            verifyNoInteractions(userAccessHelper, agentTicketLock, agentRunRepository,
                    applicationEventPublisher);
        }

        @Test
        void retry_ciFixRun_resetsTheCiRoundsOfTheOpenPullRequest() {
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            lastRun(AgentRunKind.CI_FIX, AgentRunState.TIMED_OUT);
            noOpenRun();
            planApproved();
            ownerFires();
            storesTheRun();

            service.retry(person(), organizationId, ticket.getBoardId(), ticketId);

            verify(agentPullRequestRepository).resetCiRounds(ticketId, AgentPullRequestState.OPEN, NOW);
            assertThat(queuedRun().getKind()).isEqualTo(AgentRunKind.CI_FIX);
        }

        private AgentRun failedFixRun(long commentId) {
            AgentRun fixRun = run(AgentRunKind.FIX, AgentRunState.FAILED);
            fixRun.setPlanId(planId);
            fixRun.setReviewComments(List.of(new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT, commentId,
                    "https://github.com/example/repository/pull/7#discussion_r" + commentId, "octocat", null, null,
                    "This lookup should ignore case.")));
            return fixRun;
        }

        // A FIX retry queues review comments again, which a send may be queueing at the same moment, so it
        // takes the rows a send takes, in the send's order, before it looks for an open run.
        @Test
        void retry_failedFixRun_locksThePullRequestThenTheTicketAndQueuesItsComments() {
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            AgentPullRequest pullRequest = AgentPullRequest.builder().id(UUID.randomUUID()).ticketId(ticketId)
                    .state(AgentPullRequestState.OPEN).build();
            when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            AgentRun last = failedFixRun(1L);
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(Optional.of(last));
            noOpenRun();
            planApproved();
            ownerFires();
            storesTheRun();

            service.retry(person(), organizationId, ticket.getBoardId(), ticketId);

            InOrder order = inOrder(agentPullRequestRepository, agentTicketLock, agentRunRepository);
            order.verify(agentPullRequestRepository).findByIdForUpdate(pullRequest.getId());
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES);
            order.verify(agentRunRepository).saveAndFlush(any(AgentRun.class));
            AgentRun queued = queuedRun();
            assertThat(queued.getKind()).isEqualTo(AgentRunKind.FIX);
            assertThat(queued.getReviewComments()).isEqualTo(last.getReviewComments());
        }

        // A send's FIX run that ended before the retry took the locks is the one the person sees last, so
        // the retry starts that run with its comments, not the older run it read first.
        @Test
        void retry_sendQueuedAFixRunThatEndedBeforeTheLocks_retriesThatRun() {
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            AgentRun older = failedFixRun(1L);
            AgentRun sent = failedFixRun(2L);
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                    .thenReturn(Optional.of(older), Optional.of(sent));
            noOpenRun();
            planApproved();
            ownerFires();
            storesTheRun();

            service.retry(person(), organizationId, ticket.getBoardId(), ticketId);

            assertThat(queuedRun().getReviewComments()).isEqualTo(sent.getReviewComments());
        }

        @Test
        void retry_fixRunWhoseTicketWasDeletedBeforeTheLock_throwsNotFoundAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                    .thenReturn(Optional.of(failedFixRun(1L)));
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(false);

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_039"));
            verify(agentRunRepository, never()).existsByTicketIdAndStateIn(any(), any());
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        // The fire of the FIX run a send queued held it while the retry waited for the locks: its comments
        // are the pending fix again, and the person pressed Retry without seeing the held paths. A retry
        // that missed the hold would queue the same comments a second time, so the hold is read under the
        // locks and refuses the retry.
        @Test
        void retry_fixRunHeldByItsFireWhileTheRetryWaitedForTheLocks_throwsConflictAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            AgentPullRequest pullRequest = AgentPullRequest.builder().id(UUID.randomUUID()).ticketId(ticketId)
                    .state(AgentPullRequestState.OPEN).build();
            when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            // The locking query keeps the row as the check before the locks read it; only reading it again
            // under the lock shows the hold the fire stored meanwhile.
            doAnswer((InvocationOnMock invocation) -> {
                pullRequest.setHeldRunKind(AgentRunKind.FIX);
                pullRequest.setHeldHeadSha(HELD_HEAD_SHA);
                pullRequest.setHeldPaths(new String[] {HELD_PATH});
                pullRequest.setFixPending(true);
                return null;
            }).when(entityManager).refresh(pullRequest);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            AgentRun queuedBySend = failedFixRun(1L);
            queuedBySend.setState(AgentRunState.QUEUED);
            AgentRun heldAtFire = failedFixRun(1L);
            heldAtFire.setState(AgentRunState.CANCELLED);
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                    .thenReturn(Optional.of(queuedBySend), Optional.of(heldAtFire));
            // What a retry that missed the hold would go on to find, so it would queue the comments again.
            lenient().when(agentPlanReader.findApproved(planId)).thenReturn(Optional.of(approvedView(planId)));
            lenient().when(agentRoutineService.findFiringOwner(organizationId, agentId))
                    .thenReturn(Optional.of(ownerId));
            lenient().when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_038");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentPullRequestConstant.FIELD_TICKET_ID, ticketId.toString())
                                .containsEntry(AgentPullRequestConstant.FIELD_HELD_HEAD_SHA, HELD_HEAD_SHA)
                                .containsEntry(AgentPullRequestConstant.FIELD_HELD_PATHS, List.of(HELD_PATH));
                    });
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(agentPullRequestServiceProvider, applicationEventPublisher);
            assertThat(pullRequest.getHeldRunKind()).isEqualTo(AgentRunKind.FIX);
            assertThat(pullRequest.isFixPending()).isTrue();
        }

        @Test
        void retry_planRunOverTheDailyCap_throwsTooManyRequestsAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.PLAN, AgentRunState.FAILED);
            noOpenRun();
            ownerFires();
            Instant since = NOW.minus(Duration.ofHours(24));
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN, since))
                    .thenReturn(3L);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, since)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOf(TooManyRequestsException.class);
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void retry_buildRunWhosePlanLostItsApproval_throwsConflictAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            noOpenRun();
            when(agentPlanReader.findApproved(planId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_023"));
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void retry_openRunOnTheTicket_throwsConflictAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_016"));
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        @Test
        void retry_lastRunSucceeded_throwsConflictAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
            noOpenRun();

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_023"));
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        @Test
        void retry_agentNoLongerAssigned_throwsValidationAndQueuesNothing() {
            AgentTicket ticket = ticketWith(AgentTicketStage.TODO);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            noOpenRun();
            planApproved();

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.getBoardId(), ticketId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_011"));
            verifyNoInteractions(agentRoutineService);
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        @Test
        void retry_ticketOfAnotherBoard_throwsNotFoundAndReadsNoRun() {
            ticketWith(AgentTicketStage.TODO, agentId);

            assertThatThrownBy(() -> service.retry(person(), organizationId, UUID.randomUUID(), ticketId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_039"));
            verifyNoInteractions(agentRunRepository);
        }
    }

    @Nested
    class CancelByUser {

        private UUID boardOfTheTicket() {
            AgentTicket ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            return ticket.getBoardId();
        }

        private AgentRun storedRun(AgentRunState state) {
            AgentRun run = run(AgentRunKind.BUILD, state);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            return run;
        }

        private void endsAsCancelled(AgentRun run, int rows) {
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.CANCELLED,
                    AgentRunConstant.REASON_CANCELLED_BY_USER, null, AgentRunConstant.OPEN_STATES, NOW))
                    .thenReturn(rows);
        }

        @Test
        void cancelByUser_runningRun_cancelsItKeepsTheTicketAndAsksForTheAgentsNextFire() {
            User person = person();
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.RUNNING);
            endsAsCancelled(run, 1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.CANCELLED, null, null, null, false, null, run.getCreatedAt(), null, null, NOW, null, null);
            when(agentRunMapper.toResponse(run, null, null)).thenReturn(response);

            AgentRunResponse result = service.cancelByUser(person, organizationId, boardId, ticketId, run.getId());

            assertThat(result).isEqualTo(response);
            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.CANCELLED,
                    AgentRunConstant.REASON_CANCELLED_BY_USER, null, AgentRunConstant.OPEN_STATES, NOW);
            verify(agentValidator).ensureCallerIsNotAgent(person, AgentConstant.ACTION_AGENT_RUN_CONTROL);
            verify(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        void cancelByUser_queuedRunNotFired_cancelsItAndAsksForNoFire() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.QUEUED);
            endsAsCancelled(run, 1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.CANCELLED, null, null, null, false, null, run.getCreatedAt(), null, null, NOW, null, null);
            when(agentRunMapper.toResponse(run, null, null)).thenReturn(response);

            AgentRunResponse result = service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId());

            assertThat(result).isEqualTo(response);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void cancelByUser_mapsTheRunWithItsAgent() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.QUEUED);
            endsAsCancelled(run, 1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            when(runAgentReader.agentNameOf(run)).thenReturn("Builder");
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, "Builder",
                    AgentRunKind.BUILD, AgentRunState.CANCELLED, null, null, null, false, null, run.getCreatedAt(), null,
                    null, NOW, null, null);
            when(agentRunMapper.toResponse(run, "Builder", null)).thenReturn(response);

            AgentRunResponse result = service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId());

            assertThat(result).isEqualTo(response);
        }

        // The end applies only to a QUEUED or RUNNING run, so a run that already ended keeps its end.
        @Test
        void cancelByUser_runEndedAlready_throwsConflictAndKeepsItsEnd() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.SUCCEEDED);
            endsAsCancelled(run, 0);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId()))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019"));
            verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.CANCELLED,
                    AgentRunConstant.REASON_CANCELLED_BY_USER, null, AgentRunConstant.OPEN_STATES, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void cancelByUser_neitherAdminNorOwnerOfTheRunsAgent_throwsForbiddenAndCancelsNothing() {
            User person = person();
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.RUNNING);
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));

            assertThatThrownBy(() -> service.cancelByUser(person, organizationId, boardId, ticketId, run.getId()))
                    .isSameAs(refused);
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentTicketLock, applicationEventPublisher);
        }

        @Test
        void cancelByUser_byAnAgent_throwsForbiddenAndCancelsNothing() {
            User agent = agent();
            ForbiddenException refused = refusedAsAgent(agent);

            assertThatThrownBy(() -> service.cancelByUser(agent, organizationId, UUID.randomUUID(), ticketId,
                    UUID.randomUUID())).isSameAs(refused);
            verifyNoInteractions(userAccessHelper, agentRunRepository, applicationEventPublisher);
        }

        @Test
        void cancelByUser_runOfAnotherTicket_throwsNotFoundAndCancelsNothing() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.RUNNING);
            run.setTicketId(UUID.randomUUID());

            assertThatThrownBy(() -> service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId()))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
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

            service.cancelOpenRunsOf(organizationId, ticketId, List.of(agentId, UUID.randomUUID()),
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

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DONE);

            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @Test
        void cancelOpenRunsAndCancelOpenRunsOf_lockTheTicketRowBeforeReadingItsRuns() {
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of());

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DONE);
            service.cancelOpenRunsOf(organizationId, ticketId, List.of(agentId), AgentRunConstant.REASON_AGENT_UNASSIGNED);

            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES);
        }

        @Test
        void cancelOpenRuns_runEndedMeanwhile_keepsThatEndAndAsksForNothing() {
            AgentRun running = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(running));
            endsNow(running.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DELETED, 0);

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DELETED);

            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void cancelOpenRuns_noOpenRun_changesNothing() {
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of());

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DONE);

            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class QueueAfterDecision {

        private static final String REPOSITORY = "korurlabs/sandbox";
        private static final String SHARED_PATH = "backend/src/";

        private final UUID planId = UUID.randomUUID();
        private final UUID otherTicketId = UUID.randomUUID();

        private AgentPlanVersionView decidedPlan(PlanReviewState state, int versionNumber, int latestVersionNumber) {
            AgentPlanVersionView plan = planOnLockedTicket(state, versionNumber,
                    ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId));
            AgentPlanVersionView latest = versionNumber == latestVersionNumber ? plan
                    : version(UUID.randomUUID(), PlanReviewState.OPEN, latestVersionNumber);
            when(agentPlanReader.findLatest(ticketId)).thenReturn(Optional.of(latest));
            return plan;
        }

        private AgentPlanVersionView planOnLockedTicket(PlanReviewState state, int versionNumber, AgentTicket ticket) {
            AgentPlanVersionView plan = version(planId, state, versionNumber);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentPlanReader.find(planId)).thenReturn(Optional.of(plan));
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            return plan;
        }

        private AgentPlanVersionView version(UUID id, PlanReviewState state, int versionNumber) {
            AgentPlanVersion row = AgentPlanVersion.builder()
                    .id(id)
                    .organizationId(organizationId)
                    .ticketId(ticketId)
                    .agentUserId(agentId)
                    .versionNumber(versionNumber)
                    .repositoryFullName(REPOSITORY)
                    .fileScope(new String[] {SHARED_PATH})
                    .build();
            PlanFeedbackResponse decision = decisionOn(state, versionNumber, NOW.minus(Duration.ofMinutes(1)));
            return new AgentPlanVersionView(row, "1. Add the export.", "a".repeat(64), state, decision,
                    decision == null ? List.of() : List.of(decision));
        }

        private void skipped(String reason) {
            verify(loggingService).info(any(), eq(LogLayer.SERVICE), eq(AgentRunServiceLogConstant.DECISION_SKIPPED),
                    eq(planId), eq(ticketId), eq(reason));
        }

        private void openRun(boolean open) {
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)).thenReturn(open);
        }

        private void ownerFiresAndRunIsStored() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));
        }

        private void noReplanYet(long rejectedVersions) {
            when(agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(eq(ticketId), eq(AgentRunKind.PLAN),
                    any(Instant.class))).thenReturn(false);
            when(agentPlanReader.countRejected(ticketId)).thenReturn(rejectedVersions);
        }

        private AgentRun queuedRun() {
            ArgumentCaptor<AgentRun> stored = ArgumentCaptor.forClass(AgentRun.class);
            verify(agentRunRepository).saveAndFlush(stored.capture());
            return stored.getValue();
        }

        @Test
        void queueAfterDecision_approvedNewestVersion_queuesABuildOnThePlanAndAsksForAFire() {
            decidedPlan(PlanReviewState.APPROVED, 2, 2);
            openRun(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
            ownerFiresAndRunIsStored();
            when(fileScopeOverlap.findOverlap(any(AgentPlanVersion.class))).thenReturn(Optional.empty());

            service.queueAfterDecision(organizationId, ticketId, planId);

            AgentRun queued = queuedRun();
            assertThat(queued.getKind()).isEqualTo(AgentRunKind.BUILD);
            assertThat(queued.getPlanId()).isEqualTo(planId);
            assertThat(queued.getAgentOwnerUserId()).isEqualTo(ownerId);
            assertThat(queued.getWaitingForTicketId()).isNull();
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // Two builds on the same files would leave the conflict to a person at review.
        @Test
        void queueAfterDecision_anotherTicketBuildsOnTheSameFiles_queuesAWaitingBuildAndSaysWhy() {
            decidedPlan(PlanReviewState.APPROVED, 1, 1);
            openRun(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
            ownerFiresAndRunIsStored();
            when(fileScopeOverlap.findOverlap(any(AgentPlanVersion.class)))
                    .thenReturn(Optional.of(new FileScopeOverlap.Overlap(otherTicketId, List.of(SHARED_PATH))));
            when(agentTicketQueryService.findLive(otherTicketId))
                    .thenReturn(Optional.of(AgentTicket.builder().id(otherTicketId).key("KZN-3").build()));

            service.queueAfterDecision(organizationId, ticketId, planId);

            assertThat(queuedRun().getWaitingForTicketId()).isEqualTo(otherTicketId);
            verify(agentRunTicketReporter).comment(organizationId, agentId, ticketId,
                    "Build waits for KZN-3: shared files backend/src/");
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void queueAfterDecision_rejectedVersion_queuesANewPlanRunAndAsksForAFire() {
            decidedPlan(PlanReviewState.CHANGES_REQUESTED, 1, 1);
            openRun(false);
            noReplanYet(1L);
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(eq(ticketId), eq(AgentRunKind.PLAN),
                    any(Instant.class))).thenReturn(1L);
            ownerFiresAndRunIsStored();

            service.queueAfterDecision(organizationId, ticketId, planId);

            AgentRun queued = queuedRun();
            assertThat(queued.getKind()).isEqualTo(AgentRunKind.PLAN);
            assertThat(queued.getPlanId()).isNull();
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @Test
        void queueAfterDecision_thirdRejectedVersion_queuesNothingAndSendsTheTicketBackToTodoWithAComment() {
            decidedPlan(PlanReviewState.CHANGES_REQUESTED, 3, 3);
            openRun(false);
            noReplanYet(3L);
            String runsUrl = "https://kaya.example.com/runs/boards/board/tickets/ticket";
            when(agentRunTicketReporter.ticketRunsUrl(any(UUID.class), eq(ticketId))).thenReturn(runsUrl);

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_PLAN_REJECTED_TOO_OFTEN, 3, 3L, runsUrl));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher);
        }

        // The plan run that proposed the version may still run; its finish queues the decision.
        @Test
        void queueAfterDecision_ticketHasAnOpenRun_queuesNothing() {
            decidedPlan(PlanReviewState.APPROVED, 1, 1);
            openRun(true);

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher, fileScopeOverlap);
        }

        @Test
        void queueAfterDecision_newerVersionExists_queuesNothing() {
            decidedPlan(PlanReviewState.APPROVED, 1, 2);

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher, fileScopeOverlap);
        }

        // A decision event delivered twice, or the sweep after the listener, must not build the plan twice.
        @Test
        void queueAfterDecision_approvedVersionAlreadyHasABuildRun_queuesNothing() {
            decidedPlan(PlanReviewState.APPROVED, 1, 1);
            openRun(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(true);

            service.queueAfterDecision(organizationId, ticketId, planId);

            skipped(AgentRunServiceLogConstant.SKIP_ALREADY_QUEUED);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(agentRoutineService, fileScopeOverlap, agentRunTicketReporter,
                    applicationEventPublisher);
        }

        @Test
        void queueAfterDecision_rejectedVersionWhoseNewPlanRunIsQueued_queuesNothing() {
            AgentPlanVersionView plan = decidedPlan(PlanReviewState.CHANGES_REQUESTED, 1, 1);
            openRun(false);
            when(agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    plan.decision().createdAt())).thenReturn(true);

            service.queueAfterDecision(organizationId, ticketId, planId);

            skipped(AgentRunServiceLogConstant.SKIP_ALREADY_QUEUED);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verify(agentPlanReader, never()).countRejected(any());
            verifyNoInteractions(agentRoutineService, agentRunTicketReporter, applicationEventPublisher);
        }

        // A DONE ticket is a person's decision that the work is over, so an approval on it builds nothing.
        @Test
        void queueAfterDecision_ticketDone_queuesNothing() {
            planOnLockedTicket(PlanReviewState.APPROVED, 1, ticket(AgentTicketStage.DONE, organizationId, agentId));

            service.queueAfterDecision(organizationId, ticketId, planId);

            skipped(AgentRunServiceLogConstant.SKIP_TICKET_DONE);
            verify(agentPlanReader, never()).findLatest(any());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(agentRoutineService, fileScopeOverlap, agentRunTicketReporter,
                    applicationEventPublisher);
        }

        @Test
        void queueAfterDecision_ticketGone_queuesNothingAndReadsNoPlan() {
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(false);

            service.queueAfterDecision(organizationId, ticketId, planId);

            skipped(AgentRunServiceLogConstant.SKIP_TICKET_DONE);
            verifyNoInteractions(agentPlanReader, agentRunRepository, applicationEventPublisher);
        }

        // The ticket says why an approval built nothing, so the decision is not lost without a trace.
        @Test
        void queueAfterDecision_agentCannotBeStarted_commentsOnTheTicketAndQueuesNothing() {
            decidedPlan(PlanReviewState.APPROVED, 2, 2);
            openRun(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunTicketReporter).comment(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_DECISION_NOT_QUEUED, 2, "approved"));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class QueueApprovedBuild {

        private final UUID planId = UUID.randomUUID();
        private AgentPlanVersionView plan;

        private void planOnLockedTicket(PlanReviewState state, AgentTicket ticket) {
            AgentPlanVersion row = AgentPlanVersion.builder()
                    .id(planId)
                    .organizationId(organizationId)
                    .ticketId(ticketId)
                    .agentUserId(agentId)
                    .versionNumber(1)
                    .repositoryFullName("korurlabs/sandbox")
                    .fileScope(new String[] {"backend/src/"})
                    .build();
            PlanFeedbackResponse decision = decisionOn(state, 1, NOW.minus(Duration.ofHours(2)));
            plan = new AgentPlanVersionView(row, "1. Add the export.", "a".repeat(64), state, decision,
                    List.of(decision));
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentPlanReader.find(planId)).thenReturn(Optional.of(plan));
            lenient().when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
        }

        private void newestWithoutBuildOrOpenRun() {
            when(agentPlanReader.findLatest(ticketId)).thenReturn(Optional.of(plan));
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
        }

        @Test
        void queueApprovedBuild_approvedVersionWithoutABuild_queuesTheBuildAndAsksForAFire() {
            planOnLockedTicket(PlanReviewState.APPROVED, ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId));
            newestWithoutBuildOrOpenRun();
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(fileScopeOverlap.findOverlap(any(AgentPlanVersion.class))).thenReturn(Optional.empty());
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            boolean queued = service.queueApprovedBuild(organizationId, ticketId, planId);

            assertThat(queued).isTrue();
            ArgumentCaptor<AgentRun> stored = ArgumentCaptor.forClass(AgentRun.class);
            verify(agentRunRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getKind()).isEqualTo(AgentRunKind.BUILD);
            assertThat(stored.getValue().getPlanId()).isEqualTo(planId);
            assertThat(stored.getValue().getAgentOwnerUserId()).isEqualTo(ownerId);
            InOrder order = inOrder(agentTicketLock, agentPlanReader, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentPlanReader).find(planId);
            order.verify(agentRunRepository).saveAndFlush(any(AgentRun.class));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // The decision's own queue already said so on the ticket; the sweep asks every few minutes until the
        // agent can be started, and must not say it again each time.
        @Test
        void queueApprovedBuild_agentStillCannotBeStarted_queuesNothingAndCommentsNothing() {
            planOnLockedTicket(PlanReviewState.APPROVED, ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId));
            newestWithoutBuildOrOpenRun();
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());

            boolean queued = service.queueApprovedBuild(organizationId, ticketId, planId);

            assertThat(queued).isFalse();
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verify(loggingService).debug(any(), eq(LogLayer.SERVICE), eq(AgentRunServiceLogConstant.DECISION_SKIPPED),
                    eq(planId), eq(ticketId), eq(AgentRunServiceLogConstant.SKIP_NOT_FIREABLE));
            verify(loggingService, never()).warn(any(), any(), anyString(), any(Object[].class));
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        @Test
        void queueApprovedBuild_ticketDone_queuesNothingAndLogsTheSkipAtDebug() {
            planOnLockedTicket(PlanReviewState.APPROVED, ticket(AgentTicketStage.DONE, organizationId, agentId));

            boolean queued = service.queueApprovedBuild(organizationId, ticketId, planId);

            assertThat(queued).isFalse();
            verify(loggingService).debug(any(), eq(LogLayer.SERVICE), eq(AgentRunServiceLogConstant.DECISION_SKIPPED),
                    eq(planId), eq(ticketId), eq(AgentRunServiceLogConstant.SKIP_TICKET_DONE));
            verify(loggingService, never()).info(any(), any(), anyString(), any(Object[].class));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(agentRoutineService, agentRunTicketReporter, applicationEventPublisher);
        }

        // Only an approval is built by the sweep; a rejection's next plan run is a person's Start.
        @Test
        void queueApprovedBuild_rejectedVersion_queuesNothing() {
            planOnLockedTicket(PlanReviewState.CHANGES_REQUESTED, ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId));

            boolean queued = service.queueApprovedBuild(organizationId, ticketId, planId);

            assertThat(queued).isFalse();
            verifyNoInteractions(agentRunRepository, agentRoutineService, agentRunTicketReporter,
                    applicationEventPublisher);
        }

        @Test
        void queueApprovedBuild_ticketGone_queuesNothingAndReadsNoPlan() {
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(false);

            boolean queued = service.queueApprovedBuild(organizationId, ticketId, planId);

            assertThat(queued).isFalse();
            verifyNoInteractions(agentPlanReader, agentRunRepository, applicationEventPublisher);
        }
    }

    @Nested
    class SubmitPlan {

        private static final String CONTENT = "1. Add the export.";
        private static final List<String> FILE_SCOPE = List.of("backend/src/main/java/");

        private final UUID repositoryId = UUID.randomUUID();

        private AgentRun runningPlan() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.RUNNING);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            return run;
        }

        private void kayaLists(String remoteUrl, RepositoryStatus status) {
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of(
                    new RepositoryResponse(UUID.randomUUID(), "other", "github.com/korurlabs/other", null,
                            RepositoryStatus.ACTIVE, NOW, NOW),
                    new RepositoryResponse(repositoryId, "sandbox", remoteUrl, null, status, NOW, NOW)));
        }

        private void githubInstallationLists(String... fullNames) {
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);
            List<GithubRepositoryPayload> repositories = new ArrayList<>();
            for (String fullName : fullNames) {
                repositories.add(new GithubRepositoryPayload((long) repositories.size() + 1, fullName, false));
            }
            when(githubClient.listRepositories()).thenReturn(repositories);
        }

        // GitHub names are case-insensitive, so the plan's spelling finds the listed repository and the
        // installation's repository, and the plan is stored under the Kaya repository with the name as the
        // installation spells it, the name its pull requests carry.
        @Test
        void submitPlan_activeKayaRepositoryInTheGithubInstallation_storesThePlanUnderTheInstallationName() {
            AgentRun run = runningPlan();
            kayaLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("KorurLabs/Other", "KorurLabs/Sandbox");
            AgentTicket ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            when(agentPlanReader.findLatest(ticketId)).thenReturn(Optional.empty());
            PlanVersion planVersion = PlanVersion.builder().id(UUID.randomUUID()).planId(UUID.randomUUID())
                    .number(1).content(CONTENT).build();
            when(planService.submitAgentVersion(organizationId, ticketId, agentId, repositoryId, TITLE, CONTENT))
                    .thenReturn(planVersion);
            when(agentPlanVersionRepository.saveAndFlush(any(AgentPlanVersion.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            service.submitPlan(agent(), run.getId(), new AgentPlanSubmitRequest("KorurLabs/Sandbox", CONTENT,
                    FILE_SCOPE));

            ArgumentCaptor<AgentPlanVersion> stored = ArgumentCaptor.forClass(AgentPlanVersion.class);
            verify(agentPlanVersionRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getRepositoryFullName()).isEqualTo("KorurLabs/Sandbox");
            assertThat(stored.getValue().getPlanVersionId()).isEqualTo(planVersion.getId());
        }

        // An agent's own machine token can add a repository to the Kaya list, so the list alone is not enough:
        // only an organization Owner chooses the installation's repositories.
        @Test
        void submitPlan_activeKayaRepositoryNotInTheGithubInstallation_throwsNotFoundAndStoresNoPlan() {
            AgentRun run = runningPlan();
            kayaLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("korurlabs/other");

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_041");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_REPOSITORY, "korurlabs/sandbox");
                    });
            verifyNoInteractions(planService, agentPlanVersionRepository, agentTicketLock);
        }

        @Test
        void submitPlan_githubNotConnectedForTheOrganization_throwsNotFoundAndStoresNoPlan() {
            AgentRun run = runningPlan();
            kayaLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_040"));
            verify(githubClient, never()).listRepositories();
            verifyNoInteractions(planService, agentPlanVersionRepository, agentTicketLock);
        }

        // An archived repository is closed to agents as it is to recording.
        @Test
        void submitPlan_archivedRepository_isRefusedAndStoresNoPlan() {
            AgentRun run = runningPlan();
            kayaLists("github.com/korurlabs/sandbox", RepositoryStatus.ARCHIVED);

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_009"));
            verifyNoInteractions(planService, agentPlanVersionRepository, githubClient);
        }

        // A repository on another host with the same owner and name is not the GitHub repository the plan names.
        @Test
        void submitPlan_repositoryNotOnTheKayaListAsGithubRepository_isRefusedAndStoresNoPlan() {
            AgentRun run = runningPlan();
            kayaLists("gitlab.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_009");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_REPOSITORY, "korurlabs/sandbox");
                    });
            verifyNoInteractions(planService, agentPlanVersionRepository);
        }
    }

    @Nested
    class StartPlan {

        private AgentTicket lockedTicket(AgentTicketStage status, UUID... assigneeIds) {
            AgentTicket ticket = ticket(status, organizationId, assigneeIds);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.of(ticket));
            return ticket;
        }

        private void ownerFires() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
        }

        @Test
        void startPlan_neitherAdminNorOwnerOfTheAgent_throwsForbiddenAndQueuesNothing() {
            User person = person();
            AgentTicket ticket = lockedTicket(AgentTicketStage.TODO, agentId);
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));

            assertThatThrownBy(() -> service.startPlan(person, organizationId, ticket.getBoardId(), ticketId, agentId))
                    .isSameAs(refused);
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(agentRoutineService, applicationEventPublisher);
        }

        @Test
        void startPlan_assignedAgentOnTodoTicket_queuesAPlanRunAndAsksForAFire() {
            User person = person();
            AgentTicket ticket = lockedTicket(AgentTicketStage.TODO, agentId);
            ownerFires();
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(false);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)).thenReturn(false);
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(eq(ticketId), eq(AgentRunKind.PLAN),
                    any(Instant.class))).thenReturn(0L);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            service.startPlan(person, organizationId, ticket.getBoardId(), ticketId, agentId);

            ArgumentCaptor<AgentRun> stored = ArgumentCaptor.forClass(AgentRun.class);
            verify(agentRunRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getKind()).isEqualTo(AgentRunKind.PLAN);
            assertThat(stored.getValue().getAgentOwnerUserId()).isEqualTo(ownerId);
            verify(agentValidator).ensureCallerIsNotAgent(person, AgentConstant.ACTION_AGENT_RUN_CONTROL);
            verify(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @Test
        void startPlan_ticketNotInTodo_answersConflictAndQueuesNothing() {
            AgentTicket ticket = lockedTicket(AgentTicketStage.IN_REVIEW, agentId);
            ownerFires();

            assertThatThrownBy(() -> service.startPlan(person(), organizationId, ticket.getBoardId(), ticketId,
                    agentId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_031"));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        void startPlan_ticketHasAnApprovedPlan_answersConflictAndQueuesNothing() {
            AgentTicket ticket = lockedTicket(AgentTicketStage.TODO, agentId);
            ownerFires();
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(true);

            assertThatThrownBy(() -> service.startPlan(person(), organizationId, ticket.getBoardId(), ticketId,
                    agentId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_032"));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        void startPlan_userIsNotAnAssignedAgent_answersUnprocessableAndQueuesNothing() {
            AgentTicket ticket = lockedTicket(AgentTicketStage.TODO);

            assertThatThrownBy(() -> service.startPlan(person(), organizationId, ticket.getBoardId(), ticketId,
                    agentId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_011"));
            verifyNoInteractions(agentRoutineService);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        void startPlan_agentCaller_isRefusedBeforeAnyRead() {
            User caller = agent();
            ForbiddenException refused = refusedAsAgent(caller);

            assertThatThrownBy(() -> service.startPlan(caller, organizationId, UUID.randomUUID(), ticketId, agentId))
                    .isSameAs(refused);
            verifyNoInteractions(agentTicketLock, agentRunRepository, applicationEventPublisher);
        }
    }

    // Kazan never fires a waiting run, so only a session that read its id elsewhere can ask to start it.
    @Test
    void start_runWaitsForAnotherTicket_answersConflictAndTakesNoLock() {
        AgentRun waiting = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
        waiting.setWaitingForTicketId(UUID.randomUUID());
        when(agentRunRepository.findByIdAndOrganizationId(waiting.getId(), organizationId))
                .thenReturn(Optional.of(waiting));

        assertThatThrownBy(() -> service.start(agent(), waiting.getId(), SESSION_ID, SESSION_URL, null))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_034"));
        verify(agentRunRepository, never()).lockFires(anyString());
        verifyNoInteractions(agentTicketLock);
    }
}
