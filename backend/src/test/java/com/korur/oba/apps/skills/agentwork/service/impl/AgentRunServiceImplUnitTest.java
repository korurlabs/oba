package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.skills.agentwork.dto.internal.FileScopeOverlapInternal;
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireText;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFinishRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPushAllowanceReason;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.skills.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.skills.agentwork.helper.AgentDutyRunNoticeRequester;
import com.korur.oba.apps.skills.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketOrDutyLock;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.skills.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.skills.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.identity.entity.UserAuditEntry;
import com.korur.oba.apps.skills.identity.enums.UserAuditAction;
import com.korur.oba.apps.skills.identity.service.UserAuditRecorder;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.apps.skills.plan.service.PlanService;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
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
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.service.AgentTicketAssigner;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.AgentFlow;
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
    private static final String DUTY_REMOTE = "github.com/korurlabs/sandbox";
    private static final String DUTY_WORKFLOW_PATH = ".agents/workflows/sample-workflow.md";

    // The ways a single run ends on its own, without a person's cancel.
    private enum RunEnd {
        FINISH, FAIL, REFUSED_FIRE, UNSENDABLE_FIRE
    }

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
    private AgentTicketReader agentTicketReader;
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
    private FileScopeOverlap fileScopeOverlap;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private AgentTicketAssigner agentTicketAssigner;

    private AgentRunServiceImpl service;

    private final AgentRunProperties agentRunProperties = new AgentRunProperties();

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID personId = UUID.randomUUID();
    private final Set<UUID> assignees = new HashSet<>();

    @BeforeEach
    void setUp() {
        lenient().when(agentTicketReader.isAgentAssigned(any(), any(), any()))
                .thenAnswer((InvocationOnMock invocation) -> assignees.contains(invocation.<UUID>getArgument(2)));
        lenient().when(agentTicketReader.findLiveOnBoard(any(), any(), any()))
                .thenAnswer((InvocationOnMock invocation) -> agentTicketReader
                        .findLive(invocation.<UUID>getArgument(0), invocation.<UUID>getArgument(2))
                        .filter((AgentTicketView ticket) -> invocation.<UUID>getArgument(0).equals(ticket.organizationId())
                                && invocation.<UUID>getArgument(1).equals(ticket.boardId())));
        service = new AgentRunServiceImpl(agentRunRepository, agentTicketReader, agentPlanVersionRepository, agentPlanReader,
                new AgentRunValidator(agentRunRepository, loggingService), planService, planQueryService, releaseQueryService,
                repositoryQueryService, agentRunProperties, agentRoutineService, agentTicketLock,
                applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC), loggingService,
                agentPullRequestRepository, agentRunMapper, userAccessHelper, agentValidator, userAuditRecorder,
                githubClient, fileScopeOverlap, agentRunTicketReporter, agentRunQueryService, userQueryService,
                dutyQueryService, new AgentRunTicketOrDutyLock(agentTicketLock, dutyQueryService),
                new AgentDutyRunNoticeRequester(applicationEventPublisher, loggingService), agentTicketAssigner);
    }

    // ---------- fixtures ----------

    // The duty of the run as the organization holds it now, with the given status and agent.
    private Duty dutyOf(AgentRun dutyRun, DutyStatus status, UUID dutyAgentId) {
        Duty duty = Duty.builder()
                .id(dutyRun.getDutyId())
                .organizationId(organizationId)
                .agentUserId(dutyAgentId)
                .repositoryId(UUID.randomUUID())
                .workflowName("sample-workflow")
                .status(status)
                .build();
        when(dutyQueryService.findDuty(organizationId, duty.getId())).thenReturn(Optional.of(duty));
        return duty;
    }

    private RepositoryResponse dutyRepositoryOf(Duty duty, String remoteUrl, RepositoryStatus status) {
        return new RepositoryResponse(duty.getRepositoryId(), "sandbox", remoteUrl, null, status, NOW, NOW);
    }

    private void listed(RepositoryResponse... repositories) {
        lenient().when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of(repositories));
    }

    private AgentTicketView ticket(AgentTicketStage status, UUID ticketOrganizationId, UUID... assigneeIds) {
        assignees.addAll(Arrays.asList(assigneeIds));
        return new AgentTicketView(ticketId, TICKET_KEY, TITLE, DESCRIPTION, status, false, UUID.randomUUID(),
                ticketOrganizationId, false);
    }

    private AgentTicketView drillTicket(AgentTicketStage status, UUID ticketOrganizationId, UUID... assigneeIds) {
        assignees.addAll(Arrays.asList(assigneeIds));
        return new AgentTicketView(ticketId, TICKET_KEY, TITLE, DESCRIPTION, status, false, UUID.randomUUID(),
                ticketOrganizationId, true);
    }

    // An incident the alert opened through a route with a playbook: worked without a pull request.
    private AgentTicketView incidentWithPlaybook(AgentTicketStage status, UUID... assigneeIds) {
        assignees.addAll(Arrays.asList(assigneeIds));
        return new AgentTicketView(ticketId, TICKET_KEY, TITLE, DESCRIPTION, status, false, UUID.randomUUID(),
                organizationId, true);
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

    /** A duty run of the agent that waits QUEUED and was never fired; a duty run names no ticket. */
    private AgentRun aQueuedDutyRun() {
        AgentRun dutyRun = run(AgentRunKind.DUTY, AgentRunState.QUEUED);
        dutyRun.setTicketId(null);
        dutyRun.setDutyId(UUID.randomUUID());
        return dutyRun;
    }

    // What a failed duty run asks for, so that its named person is told.
    private AgentDutyRunFailedEvent noticeOf(AgentRun dutyRun, AgentDutyRunFailure failure) {
        return new AgentDutyRunFailedEvent(organizationId, dutyRun.getId(), dutyRun.getDutyId(), agentId, failure);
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
        listed(new RepositoryResponse(releasedRepositoryId, "sandbox", "github.com/" + RELEASED_REPOSITORY, null,
                RepositoryStatus.ACTIVE, NOW, NOW));
        releasedIn(releasedRepositoryId, workflowPaths);
    }

    // Makes the repository's current release deliver the given workflows.
    private void releasedIn(UUID repositoryId, String... workflowPaths) {
        List<ReleaseEntry> manifest = new ArrayList<>();
        for (String path : workflowPaths) {
            manifest.add(new ReleaseEntry(path, "a".repeat(64), FileMode.FILE, null, 10, false, UUID.randomUUID(),
                    UUID.randomUUID(), null, null, null));
        }
        lenient().when(releaseQueryService.findLatest(organizationId, repositoryId)).thenReturn(Optional.of(
                Release.builder().repositoryId(repositoryId).number(1).manifest(manifest).build()));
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
                new PlanReferenceResponse(personId, "Ada Lovelace", null), decision, null, null, null, null, at, null, null);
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
    class QueuePlanRun {

        private void fireableAgentOnTodoTicket() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(false);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
        }

        private static final String RUNS_URL = "https://skills.example.com/runs/boards/b/tickets/t";

        /** An agent of the organization, owned by the owner, that runs in the given flow. */
        private User anAgentThatRunsIn(AgentFlow flow) {
            return User.builder()
                    .id(agentId)
                    .kind(UserKind.AGENT)
                    .agentDetail(UserAgentDetail.builder().organizationId(organizationId).ownerUserId(ownerId)
                            .flow(flow).build())
                    .build();
        }

        /**
         * A person who assigns a ROUTINE agent that the routine service cannot fire is told, in a notice from the
         * agent asked for through AgentRunTicketReporter.notifyAssigner, that the agent cannot be started.
         */
        @Test
        @DisplayName("A ROUTINE agent that cannot be started tells the person who assigned it why no plan run started")
        void routineAgentThatCannotBeFired_tellsTheAssignerTheAgentCannotBeStarted() {
            // Arrange: a ROUTINE agent for which the routine service finds no firing owner.
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());
            when(userQueryService.findAgent(organizationId, agentId))
                    .thenReturn(Optional.of(anAgentThatRunsIn(AgentFlow.ROUTINE)));

            // Act: a person assigns the agent to the ticket.
            service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId);

            // Assert: that person, and only that person, is told the agent cannot be started.
            verify(agentRunTicketReporter).notifyAssigner(organizationId, agentId, ticketId, personId,
                    AgentRunConstant.NO_PLAN_RUN_REASON_AGENT_NOT_STARTABLE);
        }

        /**
         * A person who assigns an API agent, which an assignment never starts, gets no notice: AgentRunTicketReporter is never
         * asked for one, nothing is published, and no run is read or queued.
         */
        @Test
        @DisplayName("Assigning an API agent, which an assignment never starts, tells nobody")
        void apiAgent_tellsNobody() {
            // Arrange: an API agent, which the routine service never fires.
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());
            when(userQueryService.findAgent(organizationId, agentId))
                    .thenReturn(Optional.of(anAgentThatRunsIn(AgentFlow.API)));

            // Act: a person assigns the agent to the ticket.
            Optional<AgentRun> queuedRun = service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN,
                    personId);

            // Assert: no run is queued, no notice is asked for, and nothing at all is published.
            assertThat(queuedRun).isEmpty();
            verify(agentRunTicketReporter, never()).notifyAssigner(any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher, agentRunRepository);
        }

        /**
         * An assignment on a ticket in any stage other than TODO tells the person who made it, in a notice from the
         * agent asked for through AgentRunTicketReporter.notifyAssigner, that the ticket is not in TODO, with the link to
         * the ticket's agent runs.
         */
        @ParameterizedTest
        @EnumSource(value = AgentTicketStage.class, names = "TODO", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("An assignment on a ticket outside TODO tells the assigner to move the ticket to TODO")
        void ticketNotInTodo_tellsTheAssignerToMoveTheTicketToTodo(AgentTicketStage status) {
            // Arrange: a fireable agent and a ticket in another stage than TODO, whose agent runs have a link.
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(status, organizationId)));
            when(agentRunTicketReporter.ticketRunsUrl(any(UUID.class), eq(ticketId))).thenReturn(RUNS_URL);

            // Act: a person assigns the agent to the ticket.
            service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId);

            // Assert: that person is told to move the ticket to TODO, with the link to its agent runs.
            verify(agentRunTicketReporter).notifyAssigner(organizationId, agentId, ticketId, personId,
                    String.format(AgentRunConstant.NO_PLAN_RUN_REASON_TICKET_NOT_TODO, RUNS_URL));
        }

        /**
         * An assignment on a TODO ticket that already has an approved plan tells the person who made it, in a notice
         * from the agent asked for through AgentRunTicketReporter.notifyAssigner, that the approved plan is built and not
         * planned again, with the link to the ticket's agent runs.
         */
        @Test
        @DisplayName("An assignment on a ticket with an approved plan tells the assigner it is built, not planned again")
        void ticketWithApprovedPlan_tellsTheAssignerThePlanIsBuiltNotPlannedAgain() {
            // Arrange: a fireable agent and a TODO ticket with an approved plan, whose agent runs have a link.
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(true);
            when(agentRunTicketReporter.ticketRunsUrl(any(UUID.class), eq(ticketId))).thenReturn(RUNS_URL);

            // Act: a person assigns the agent to the ticket.
            service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId);

            // Assert: that person is told the approved plan is built, with the link to the ticket's agent runs.
            verify(agentRunTicketReporter).notifyAssigner(organizationId, agentId, ticketId, personId,
                    String.format(AgentRunConstant.NO_PLAN_RUN_REASON_PLAN_APPROVED, RUNS_URL));
        }

        /**
         * An assignment made by an agent is skipped before anything is read, so AgentRunTicketReporter is never asked for a
         * notice to anybody.
         */
        @Test
        @DisplayName("An assignment made by an agent tells nobody")
        void assignmentByAnAgent_tellsNobody() {
            // Arrange: nothing is stubbed, because an agent's assignment reads nothing.

            // Act: an agent assigns the agent to the ticket.
            service.queuePlanRun(organizationId, ticketId, agentId, UserKind.AGENT, personId);

            // Assert: no notice is asked for.
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * An assignment on a ticket that is deleted or of another organization is skipped, so AgentRunTicketReporter is never
         * asked for a notice to anybody.
         */
        @Test
        @DisplayName("An assignment on a deleted ticket, or one of another organization, tells nobody")
        void ticketUnknown_tellsNobody() {
            // Arrange: a fireable agent and a ticket that is not live in the organization.
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            // Act: a person assigns the agent to the ticket.
            service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId);

            // Assert: no notice is asked for.
            verifyNoInteractions(agentRunTicketReporter);
        }

        private void planRunsInWindow(long count) {
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    NOW.minus(Duration.ofHours(24)))).thenReturn(count);
        }

        /**
         * A person who assigns an agent with a firing owner to a TODO ticket with two plan runs in the last 24 hours
         * stores a QUEUED, unfired PLAN run for the organization, the ticket, the agent and that owner, gets that run
         * back and publishes a fire request for the agent.
         */
        @Test
        void personAssignsFireableAgentToTodoTicket_queuesPlanRunWithTheOwnerAndAsksForItsFire() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(2);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            Optional<AgentRun> result = service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN,
                    personId);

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
        /**
         * An assignment made by an agent returns no run and touches neither the routine service, the ticket lock, the
         * runs nor the event publisher.
         */
        @Test
        void assignmentByAnAgent_queuesNothingAndReadsNothing() {
            Optional<AgentRun> result = service.queuePlanRun(organizationId, ticketId, agentId, UserKind.AGENT,
                    personId);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentRoutineService, agentTicketLock, agentRunRepository, applicationEventPublisher);
        }

        // A person assignee, or an agent without routine or ACTIVE human owner, never meets the 409 or 429.
        /**
         * An assignee for whom the routine service finds no firing owner returns no run, touches neither the ticket
         * lock nor the runs and requests no fire, so neither the open-run check nor the daily limit is reached.
         */
        @Test
        void userThatCannotBeFired_queuesNothingAndChecksNoLimit() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());

            Optional<AgentRun> result = service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN,
                    personId);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentTicketLock, agentRunRepository);
            verify(applicationEventPublisher, never()).publishEvent(any(AgentRunFireRequestedEvent.class));
        }

        /**
         * A ticket in any stage other than TODO gets no plan run: nothing is returned, no run is read or stored and no
         * fire is requested.
         */
        @ParameterizedTest
        @EnumSource(value = AgentTicketStage.class, names = "TODO", mode = EnumSource.Mode.EXCLUDE)
        void ticketNotInTodo_queuesNothing(AgentTicketStage status) {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket(status, organizationId)));

            Optional<AgentRun> result = service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN,
                    personId);

            assertThat(result).isEmpty();
            verifyNoInteractions(agentRunRepository);
            verify(applicationEventPublisher, never()).publishEvent(any(AgentRunFireRequestedEvent.class));
        }

        /**
         * A ticket that is deleted or of another organization than the assignment's reads as unknown and gets no plan
         * run: nothing is returned, no run is read or stored and no fire is requested.
         */
        @Test
        void ticketUnknown_queuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            assertThat(service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId)).isEmpty();
            verifyNoInteractions(agentRunRepository, applicationEventPublisher);
        }

        /**
         * A TODO ticket that already has an approved plan gets no new plan run, because an approved plan is built, not
         * planned again: nothing is returned, no run is read or stored and no fire is requested.
         */
        @Test
        void ticketWithApprovedPlan_queuesNoNewPlanRun() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(true);

            assertThat(service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId)).isEmpty();
            verifyNoInteractions(agentRunRepository);
            verify(applicationEventPublisher, never()).publishEvent(any(AgentRunFireRequestedEvent.class));
        }

        /**
         * A TODO ticket that still has a QUEUED or RUNNING run refuses the assignment with a ConflictException of code
         * SKL_AGW_016 and status 409, stores no run and requests no fire, so a ticket never has two open runs.
         */
        @Test
        void ticketWithOpenRun_throws409AndQueuesNothing() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_016");
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    });
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * With two plan runs of the ticket in the last 24 hours, a third plan run is still queued.
         */
        @Test
        void thirdPlanRunOfTheDay_isStillQueued() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(2);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            assertThat(service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId)).isPresent();
        }

        /**
         * With three plan runs of the ticket in the last 24 hours, a fourth is refused with a TooManyRequestsException
         * of code GEN_API_004 with a wait of 4 hours, the time until the oldest run, created 20 hours ago, leaves the
         * 24-hour window, and no error values. No run is stored and no fire is requested.
         */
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

            assertThatThrownBy(() -> service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId))
                    .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("GEN_API_004");
                        assertThat(exception.getRetryAfter()).isEqualTo(Duration.ofHours(4));
                        assertThat(exception.getErrorValues()).isNull();
                    });
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * When the limit of three plan runs is hit but no oldest plan run is found in the window any more, as when it
         * leaves the window at that moment, the refusal names the shortest wait, AgentRunConstant.MIN_RETRY_AFTER.
         */
        @Test
        void limitReachedAndOldestAboutToLeave_namesTheShortestWait() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(3);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, NOW.minus(Duration.ofHours(24)))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId))
                    .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) ->
                            assertThat(exception.getRetryAfter()).isEqualTo(AgentRunConstant.MIN_RETRY_AFTER));
        }

        // Two assignments that pass the check at once: the partial unique index refuses the second as the same 409.
        /**
         * When storing the new run hits the one-open-run unique constraint, queuing the plan run throws the same
         * ConflictException of code SKL_AGW_016 as the check before it and requests no fire.
         */
        @Test
        void runQueuedInParallel_indexRefusal_throws409() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(0);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenThrow(violationOf(AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT));

            assertThatThrownBy(() -> service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_016"));
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * An integrity violation of another constraint than the one-open-run index, here the owner's foreign key, is
         * rethrown as the same exception and no fire is requested, so only a parallel run becomes a 409.
         */
        @Test
        void otherIntegrityViolation_isRethrownUnchanged() {
            fireableAgentOnTodoTicket();
            planRunsInWindow(0);
            DataIntegrityViolationException violation = violationOf("agent_runs_agent_owner_user_id_fk");
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenThrow(violation);

            assertThatThrownBy(() -> service.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, personId))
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

        /**
         * An agent with two busy runs, as many as it may have, gets no claim: the agent's fire lock is taken, but no
         * queued run is read and none is claimed.
         */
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

        /**
         * An agent with a free slot whose routine was fired 20 times in the last hour, its whole fire budget, gets no
         * claim and no run is claimed for a fire.
         */
        @Test
        void routineUsedItsFiresOfTheHour_claimsNothing() {
            when(agentRunRepository.countBusy(agentId, AgentRunState.RUNNING, AgentRunState.QUEUED,
                    RoutineFireStatus.FIRED)).thenReturn(0L);
            when(agentRunRepository.countByAgentUserIdAndFiredAtAfter(agentId, NOW.minus(Duration.ofHours(1))))
                    .thenReturn(20L);

            assertThat(service.claimNextFire(organizationId, agentId)).isEmpty();
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
        }

        /**
         * An agent with a free slot and fire budget left but no unfired QUEUED run gets no claim.
         */
        @Test
        void nothingQueued_claimsNothing() {
            slotsAndBudgetFree();
            queued();

            assertThat(service.claimNextFire(organizationId, agentId)).isEmpty();
        }

        /**
         * Of queued runs of every kind, read as PLAN, BUILD, FIX, CI_FIX, a claim is tried for CI_FIX first,
         * then FIX, then BUILD, then PLAN, so the work closest to review moves first. The first three claims
         * find their run taken by a parallel change, so every attempt is made, in that order, and the PLAN
         * run, tried last, is the one claimed.
         */
        @Test
        void queuedRunsOfEveryKind_claimsCiFixBeforeFixBeforeBuildBeforePlan() {
            slotsAndBudgetFree();
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun build = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            AgentRun fix = run(AgentRunKind.FIX, AgentRunState.QUEUED);
            AgentRun ciFix = run(AgentRunKind.CI_FIX, AgentRunState.QUEUED);
            queued(plan, build, fix, ciFix);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_REVIEW, organizationId)));
            // A claim that updates no row lost its run to a parallel change, so the service moves on to the
            // next run; only the last one in the fire order is still QUEUED.
            when(agentRunRepository.claimForFire(ciFix.getId(), AgentRunState.QUEUED, NOW)).thenReturn(0);
            when(agentRunRepository.claimForFire(fix.getId(), AgentRunState.QUEUED, NOW)).thenReturn(0);
            when(agentRunRepository.claimForFire(build.getId(), AgentRunState.QUEUED, NOW)).thenReturn(0);
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            assertThat(claim).map(AgentRunFireClaim::runId).contains(plan.getId());
            InOrder fireOrder = inOrder(agentRunRepository);
            fireOrder.verify(agentRunRepository).claimForFire(ciFix.getId(), AgentRunState.QUEUED, NOW);
            fireOrder.verify(agentRunRepository).claimForFire(fix.getId(), AgentRunState.QUEUED, NOW);
            fireOrder.verify(agentRunRepository).claimForFire(build.getId(), AgentRunState.QUEUED, NOW);
            fireOrder.verify(agentRunRepository).claimForFire(plan.getId(), AgentRunState.QUEUED, NOW);
        }

        /**
         * Of two queued PLAN runs, read oldest first, the older one is claimed, so runs of one kind fire in the order
         * they were queued.
         */
        @Test
        void twoQueuedRunsOfOneKind_claimsTheOlder() {
            slotsAndBudgetFree();
            AgentRun older = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun newer = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(older, newer);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentRunRepository.claimForFire(older.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(older.getId());
        }

        /**
         * The fire text of a claimed PLAN run is the JSON of format version 1, the run id, the kind PLAN and the ticket
         * key, and it holds neither the ticket's title nor its description.
         */
        @Test
        void claimedRun_fireTextNamesTheFormatTheRunItsKindAndTheTicketKey() {
            slotsAndBudgetFree();
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(plan);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            AgentRunFireClaim claim = service.claimNextFire(organizationId, agentId).orElseThrow();

            assertThat(JsonUtil.fromJson(claim.fireText(), AgentRunFireText.class))
                    .isEqualTo(new AgentRunFireText(1, plan.getId(), AgentRunKind.PLAN, TICKET_KEY));
            assertThat(claim.fireText()).doesNotContain(TITLE).doesNotContain(DESCRIPTION);
        }

        /**
         * A queued FIX run whose ticket was deleted, so its ticket id is null, is cancelled with the ticket-deleted
         * reason and never claimed, the queued PLAN run after it is claimed instead, and no fire is requested.
         */
        @Test
        void runWhoseTicketWasDeleted_isCancelledAndTheNextRunIsClaimed() {
            slotsAndBudgetFree();
            AgentRun orphan = run(AgentRunKind.FIX, AgentRunState.QUEUED);
            orphan.setTicketId(null);
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(orphan, plan);
            workflowsPublished();
            endsNow(orphan.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DELETED, 1);
            when(agentTicketReader.findLive(organizationId, null)).thenReturn(Optional.empty());
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentRunRepository.claimForFire(plan.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(plan.getId());
            verify(agentRunRepository, never()).claimForFire(eq(orphan.getId()), any(), any());
            // The orphan was never fired, so it held no slot and asks for no further fire.
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * When the conditional claim of the first queued run updates no row, because another fire claimed it meanwhile,
         * the next queued run is claimed.
         */
        @Test
        void runClaimedByAnotherFireMeanwhile_claimsTheNext() {
            slotsAndBudgetFree();
            AgentRun first = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentRun second = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(first, second);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            when(agentRunRepository.claimForFire(first.getId(), AgentRunState.QUEUED, NOW)).thenReturn(0);
            when(agentRunRepository.claimForFire(second.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            assertThat(service.claimNextFire(organizationId, agentId)).map(AgentRunFireClaim::runId)
                    .contains(second.getId());
        }

        // A fire would start a session that has no workflow to follow, so the run fails before it.
        /**
         * When the active repository's release delivers only the PLAN workflow, a queued BUILD run is not claimed: its
         * ticket row is locked before the run ends FAILED with the workflow-not-published reason, the ticket gets the
         * comment that names the BUILD kind and .agents/workflows/agent-run-build.md, and the queued PLAN run is
         * claimed.
         */
        @Test
        void runWhoseWorkflowIsNotPublished_failsUnfiredReportsItAndTheNextRunIsClaimed() {
            slotsAndBudgetFree();
            AgentRun build = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            AgentRun plan = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            queued(plan, build);
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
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

        @Test
        @DisplayName("A queued run of an active duty is claimed with a fire text that names no ticket")
        void runOfAnActiveDuty_isClaimedWithoutATicket() {
            // Arrange: a duty run whose duty's repository releases its workflow.
            slotsAndBudgetFree();
            AgentRun dutyRun = aQueuedDutyRun();
            Duty duty = dutyOf(dutyRun, DutyStatus.ACTIVE, agentId);
            listed(dutyRepositoryOf(duty, DUTY_REMOTE, RepositoryStatus.ACTIVE));
            releasedIn(duty.getRepositoryId(), DUTY_WORKFLOW_PATH);
            queued(dutyRun);
            when(agentRunRepository.claimForFire(dutyRun.getId(), AgentRunState.QUEUED, NOW)).thenReturn(1);

            // Act: the agent's next run is claimed.
            AgentRunFireClaim claim = service.claimNextFire(organizationId, agentId).orElseThrow();

            // Assert: the fire names the run and its kind, and a claim needs no duty lock.
            assertThat(JsonUtil.fromJson(claim.fireText(), AgentRunFireText.class))
                    .isEqualTo(new AgentRunFireText(1, dutyRun.getId(), AgentRunKind.DUTY, null));
            verify(dutyQueryService, never()).lockDuty(any(), any());
        }

        @ParameterizedTest
        @CsvSource({
                "STOPPED, false, DUTY_STOPPED",
                "PAUSED, false, DUTY_CHANGED",
                "ACTIVE, true, DUTY_CHANGED"
        })
        @DisplayName("A queued run that its duty no longer wants is cancelled with the reason and never claimed")
        void runItsDutyNoLongerWants_isCancelled(DutyStatus status, boolean givenToAnotherAgent, String reason) {
            // Arrange: the duty was stopped, paused or given to another agent after the run was queued.
            slotsAndBudgetFree();
            AgentRun dutyRun = aQueuedDutyRun();
            UUID dutyAgentId;
            if (givenToAnotherAgent) {
                dutyAgentId = UUID.randomUUID();
            } else {
                dutyAgentId = agentId;
            }
            dutyOf(dutyRun, status, dutyAgentId);
            queued(dutyRun);
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, reason, 1);

            // Act: the agent's next run is claimed.
            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            // Assert: nothing is fired, and the cancel is no failure to tell anybody about.
            assertThat(claim).isEmpty();
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A queued run whose duty is gone is cancelled as changed")
        void runWhoseDutyIsGone_isCancelled() {
            // Arrange: no duty is found for the run.
            slotsAndBudgetFree();
            AgentRun dutyRun = aQueuedDutyRun();
            queued(dutyRun);
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_DUTY_CHANGED, 1);

            // Act: the agent's next run is claimed.
            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            // Assert: nothing is fired, and the cancel is no failure to tell anybody about.
            assertThat(claim).isEmpty();
            verifyNoInteractions(applicationEventPublisher);
        }

        @ParameterizedTest
        @CsvSource({
                "github.com/korurlabs/sandbox, ACTIVE, ",
                "github.com/korurlabs/sandbox, ACTIVE, .agents/workflows/other-workflow.md",
                "github.com/korurlabs/sandbox, ARCHIVED, .agents/workflows/sample-workflow.md",
                "gitlab.com/korurlabs/sandbox, ACTIVE, .agents/workflows/sample-workflow.md",
                "github.com/korurlabs/sandbox, , .agents/workflows/sample-workflow.md"
        })
        @DisplayName("A duty run whose own repository cannot serve its workflow fails, locked as fire, duty, run")
        void dutyWorkflowNotUsable_failsTheRunUnfired(String remoteUrl, RepositoryStatus status,
                String releasedByDutyRepository) {
            // Arrange
            // Another repository of the organization always releases the duty's workflow. A duty repository without a
            // status is one the organization no longer lists.
            slotsAndBudgetFree();
            AgentRun dutyRun = aQueuedDutyRun();
            Duty duty = dutyOf(dutyRun, DutyStatus.ACTIVE, agentId);
            UUID otherRepositoryId = UUID.randomUUID();
            RepositoryResponse other = new RepositoryResponse(otherRepositoryId, "other", "github.com/korurlabs/other",
                    null, RepositoryStatus.ACTIVE, NOW, NOW);
            if (status == null) {
                listed(other);
            } else {
                listed(dutyRepositoryOf(duty, remoteUrl, status), other);
            }
            releasedIn(otherRepositoryId, DUTY_WORKFLOW_PATH);
            if (releasedByDutyRepository != null) {
                releasedIn(duty.getRepositoryId(), releasedByDutyRepository);
            }
            queued(dutyRun);
            endsNow(dutyRun.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);

            // Act: the agent's next run is claimed.
            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            // Assert
            // Nothing is fired, and no ticket is locked or told.
            assertThat(claim).isEmpty();
            verify(agentRunRepository, never()).claimForFire(any(), any(), any());
            verifyNoInteractions(agentTicketLock, agentRunTicketReporter);
            // The named person is to be told that the run never started.
            verify(applicationEventPublisher).publishEvent(noticeOf(dutyRun, AgentDutyRunFailure.NEVER_STARTED));
            // The duty row is taken after the fire lock and before the run row.
            InOrder order = inOrder(agentRunRepository, dutyQueryService);
            order.verify(agentRunRepository).lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyRun.getDutyId());
            order.verify(agentRunRepository).end(eq(dutyRun.getId()), eq(AgentRunState.FAILED),
                    eq(AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED), isNull(), any(), any());
        }

        @Test
        @DisplayName("A duty run that ended before its missing workflow could fail it asks for no notice")
        void dutyRunWithoutAWorkflowEndedMeanwhile_asksForNoNotice() {
            // Arrange: the duty's workflow is not released, and the run has ended by the time the claim fails it.
            slotsAndBudgetFree();
            AgentRun dutyRun = aQueuedDutyRun();
            dutyOf(dutyRun, DutyStatus.ACTIVE, agentId);
            queued(dutyRun);
            endsNow(dutyRun.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 0);

            // Act: the agent's next run is claimed.
            Optional<AgentRunFireClaim> claim = service.claimNextFire(organizationId, agentId);

            // Assert: nothing is fired, and nobody is told.
            assertThat(claim).isEmpty();
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Locking what a run works for before the run ends")
    class EndOfARun {

        @ParameterizedTest
        @EnumSource(RunEnd.class)
        @DisplayName("A duty run locks its duty before the run row is written, and no ticket")
        void dutyRun_locksItsDutyBeforeTheRun(RunEnd end) {
            // Arrange: a duty run.
            AgentRun dutyRun = aQueuedDutyRun();

            // Act: the run ends this way.
            endRun(dutyRun, end, 1);

            // Assert: the duty row is taken first.
            InOrder order = inOrder(dutyQueryService, agentRunRepository);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyRun.getDutyId());
            switch (end) {
                case FINISH, FAIL -> order.verify(agentRunRepository).endAndClear(eq(dutyRun.getId()), any(), any(),
                        any(), any(), any());
                case REFUSED_FIRE -> order.verify(agentRunRepository).recordFire(eq(dutyRun.getId()), any(), any(),
                        any(), any());
                case UNSENDABLE_FIRE -> order.verify(agentRunRepository).end(eq(dutyRun.getId()), any(), any(), any(),
                        any(), any());
            }
            verifyNoInteractions(agentTicketLock);
        }

        @ParameterizedTest
        @CsvSource({
                "FAIL, FAILED",
                "REFUSED_FIRE, NEVER_STARTED",
                "UNSENDABLE_FIRE, NEVER_STARTED"
        })
        @DisplayName("A duty run that fails asks once for the notice that says how it failed")
        void failedDutyRun_asksForItsNotice(RunEnd end, AgentDutyRunFailure failure) {
            // Arrange: a duty run.
            AgentRun dutyRun = aQueuedDutyRun();

            // Act: the run fails this way.
            endRun(dutyRun, end, 1);

            // Assert: the named person is to be told once.
            verify(applicationEventPublisher).publishEvent(noticeOf(dutyRun, failure));
        }

        @Test
        @DisplayName("A duty run that succeeds asks for no notice")
        void successfulDutyRun_asksForNoNotice() {
            // Arrange: a duty run.
            AgentRun dutyRun = aQueuedDutyRun();

            // Act: its session finishes it.
            endRun(dutyRun, RunEnd.FINISH, 1);

            // Assert: nobody is told of a failure.
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
        }

        @ParameterizedTest
        @EnumSource(value = RunEnd.class, names = {"FAIL", "REFUSED_FIRE", "UNSENDABLE_FIRE"})
        @DisplayName("A duty run that another call ended first asks for no notice")
        void dutyRunEndedMeanwhile_asksForNoNotice(RunEnd end) {
            // Arrange: a duty run.
            AgentRun dutyRun = aQueuedDutyRun();

            // Act: the run is failed this way after it has already ended.
            Throwable refusal = catchThrowable(() -> endRun(dutyRun, end, 0));

            // Assert: only the session is told that its run had ended, and no notice is asked for.
            if (end == RunEnd.FAIL) {
                assertThat(refusal).isInstanceOf(ConflictException.class);
            } else {
                assertThat(refusal).isNull();
            }
            verifyNoInteractions(applicationEventPublisher);
        }

        @ParameterizedTest
        @EnumSource(RunEnd.class)
        @DisplayName("A ticket run locks no duty and asks for no duty notice")
        void ticketRun_locksNoDuty(RunEnd end) {
            // Arrange: a fix run on a ticket, which finishes without a pull request of its own.
            AgentRun fixRun = run(AgentRunKind.FIX, AgentRunState.QUEUED);

            // Act: the run ends this way.
            endRun(fixRun, end, 1);

            // Assert: no duty is read or locked, and no duty notice is asked for.
            verifyNoInteractions(dutyQueryService);
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
        }

        // Ends the run the given way, from the state that way ends a run from. No row means it had ended before.
        private void endRun(AgentRun run, RunEnd end, int rows) {
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            switch (end) {
                case FINISH -> {
                    running(run);
                    when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                            AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(rows);
                    service.finish(agent(), run.getId(), null);
                }
                case FAIL -> {
                    running(run);
                    when(agentRunRepository.endAndClear(run.getId(), AgentRunState.FAILED, "VERIFICATION_FAILED", null,
                            AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(rows);
                    service.fail(agent(), run.getId(), new AgentRunFailRequest("VERIFICATION_FAILED", null));
                }
                case REFUSED_FIRE -> {
                    endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, rows);
                    service.recordFire(run.getId(),
                            new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null, null));
                }
                case UNSENDABLE_FIRE -> {
                    endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_SKIPPED, rows);
                    service.failUnfireable(run.getId());
                }
            }
        }

        private void running(AgentRun run) {
            run.setState(AgentRunState.RUNNING);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
        }
    }

    @Nested
    class RecordFire {

        /**
         * A FIRED answer records the status, the session id, the session URL and the time on the run and ends
         * nothing, so the run stays QUEUED until its session starts it. The ticket is not reported on and no fire is
         * requested.
         */
        @Test
        void fired_recordsTheAnswerAndKeepsTheRunQueued() {
            UUID runId = UUID.randomUUID();

            service.recordFire(runId, new RoutineFireResult(RoutineFireStatus.FIRED, 200, SESSION_ID, SESSION_URL));

            verify(agentRunRepository).recordFire(runId, RoutineFireStatus.FIRED, SESSION_ID, SESSION_URL, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        // A rate limit or a vendor failure keeps the run QUEUED for the sweeper's refire.
        /**
         * A RATE_LIMITED or FAILED answer records the status without a session URL and ends nothing, so the run stays
         * QUEUED, and the ticket is not reported on.
         */
        @ParameterizedTest
        @EnumSource(value = RoutineFireStatus.class, names = {"RATE_LIMITED", "FAILED"})
        void refusedForNow_recordsTheAnswerAndKeepsTheRunQueued(RoutineFireStatus status) {
            UUID runId = UUID.randomUUID();

            service.recordFire(runId, new RoutineFireResult(status, 429, null, null));

            verify(agentRunRepository).recordFire(runId, status, null, null, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * An UNAUTHORIZED answer for a queued PLAN run takes the ticket row before it records the answer on the run,
         * ends the run FAILED with the fire-unauthorized reason and reports the end on the ticket in the agent's name,
         * with the comment that names the PLAN kind. No fire is requested.
         */
        @Test
        void unauthorized_failsTheRunMovesTheTicketToTodoAndCommentsInTheAgentsName() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null, null));

            // The end writes the ticket, so its row is taken before the record takes the run row.
            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).recordFire(run.getId(), RoutineFireStatus.UNAUTHORIZED, null, null, NOW);
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_FIRE_UNAUTHORIZED, AgentRunKind.PLAN));
            // The next run would meet the same refused secret, so nothing else is fired.
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * An UNAUTHORIZED answer for a run that ended meanwhile, so its FAILED end updates no row, keeps that earlier
         * end: the ticket is neither read nor reported on.
         */
        @Test
        void unauthorizedForRunCancelledMeanwhile_keepsTheCancelAndReportsNothing() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 0);

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null, null));

            // The ticket row is locked before the end is tried, but the ticket is neither read nor written.
            verify(agentTicketReader, never()).findLive(any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * An UNAUTHORIZED answer for a run whose ticket is no longer live ends the run FAILED but reports nothing,
         * because a deleted ticket can be neither moved nor commented on.
         */
        @Test
        void unauthorizedOnDeletedTicket_failsTheRunWithoutMoveOrComment() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null, null));

            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * An UNAUTHORIZED answer for a run on a ticket that no longer lists its agent still asks the ticket reporter to
         * report the end, with the run's agent id and the fire-unauthorized comment for the PLAN kind. The service does
         * not check the agent itself and leaves a missing agent to the reporter.
         */
        @Test
        void unauthorizedForDeletedAgent_movesTheTicketAndLeavesTheMissingAgentToTheReporter() {
            AgentRun run = run(AgentRunKind.PLAN, AgentRunState.QUEUED);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, 1);
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId)));

            service.recordFire(run.getId(), new RoutineFireResult(RoutineFireStatus.UNAUTHORIZED, 401, null, null));

            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_FIRE_UNAUTHORIZED, AgentRunKind.PLAN));
        }
    }

    @Nested
    class FailUnfireable {

        /**
         * A claimed BUILD run that can no longer be fired has its ticket row locked before it ends FAILED with the
         * fire-skipped reason, and the end is reported on the ticket with the comment that names the BUILD kind. No
         * fire is requested.
         */
        @Test
        void agentOrOwnerNoLongerQualifies_failsTheRunMovesTheTicketAndComments() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            endsNow(run.getId(), AgentRunState.FAILED, AgentRunConstant.REASON_FIRE_SKIPPED, 1);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));

            service.failUnfireable(run.getId());

            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).end(eq(run.getId()), eq(AgentRunState.FAILED),
                    eq(AgentRunConstant.REASON_FIRE_SKIPPED), isNull(), any(), any());
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_FIRE_SKIPPED, AgentRunKind.BUILD));
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * Failing an unfireable run that does not exist throws a NotFoundException of code SKL_AGW_012.
         */
        @Test
        void runMissing_throws404() {
            UUID runId = UUID.randomUUID();
            when(agentRunRepository.findById(runId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.failUnfireable(runId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_012"));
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
        /**
         * A queued BUILD run whose plan names a repository that is not on the organization's Skills repository list ends
         * FAILED with the workflow-not-published reason, and the start is refused with a ConflictException of code
         * SKL_AGW_026 without reading any release, although another repository releases every workflow.
         */
        @Test
        void buildRunWhosePlanRepositoryHasNoReleasedWorkflow_failsAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.BUILD);
            workflowsPublished();
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(
                    AgentPlanVersion.builder().id(planId).repositoryFullName("korurlabs/unlisted").build()));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            endsNow(run.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_026"));
            verify(releaseQueryService, never()).findLatest(any(), any());
        }

        // The fired run held a slot of its agent; its failure lets the agent's next queued run be fired.
        /**
         * A fired FIX run whose plan's repository releases only the PLAN and BUILD workflows refuses the start with a
         * ConflictException of code SKL_AGW_026 that names the agent-run-fix workflow. The run is not started, it ends
         * FAILED, the ticket gets the comment that names the FIX kind and .agents/workflows/agent-run-fix.md, and a
         * fire is requested for the agent.
         */
        @Test
        void workflowNotPublished_failsTheRunReportsItAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.FIX);
            run.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            AgentTicketView ticket = ticket(AgentTicketStage.IN_REVIEW, organizationId, agentId);
            User agent = agent();
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
            released(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(AgentRunKind.PLAN),
                    AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(AgentRunKind.BUILD));
            UUID planId = UUID.randomUUID();
            run.setPlanId(planId);
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(
                    AgentPlanVersion.builder().id(planId).repositoryFullName(RELEASED_REPOSITORY).build()));
            endsNow(run.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);

            assertThatThrownBy(() -> service.start(agent, run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_026");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentWorkflowConstant.FIELD_WORKFLOW, "agent-run-fix");
                    });
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId, String.format(
                    AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, AgentRunKind.FIX,
                    ".agents/workflows/agent-run-fix.md"));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
        }

        /**
         * A queued PLAN run on a TODO ticket starts as RUNNING with a two-hour deadline, the session id and URL and the
         * ticket's current title, description and their SHA-256, the ticket moves from TODO to IN_PROGRESS, and the
         * agent's card shows the ticket as PLANNING.
         */
        @Test
        void queuedPlanRun_startsWithTheCurrentTicketTextAndMovesTheTicketToInProgress() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(2), TITLE, DESCRIPTION, AgentRunTicketText.sha256(TITLE, DESCRIPTION));

            AgentRun result = service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            assertThat(result.getState()).isEqualTo(AgentRunState.RUNNING);
            verify(agentRunTicketReporter).move(organizationId, ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_START,
                    AgentTicketStage.IN_PROGRESS);
            verify(agentRunTicketReporter).reportPhase(organizationId, ticketId, agentId, AgentWorkPhase.PLANNING);
        }

        // The fire lock, then the ticket row, then the run row: the order a fire claim and a ticket update keep.
        /**
         * A start takes the agent's fire lock, then the ticket row, then counts the agent's RUNNING runs and reads the
         * release, and only then starts the run, in that order, so a start never deadlocks with a fire claim or a
         * ticket update.
         */
        @Test
        void queuedRun_locksTheAgentThenTheTicketThenStartsTheRun() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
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

        /**
         * An accepted start writes an AGENT_RUN_STARTED entry on the agent's audit trail, with the agent as user and
         * actor, the run's organization and the run id, session id and session URL as details, so a start made with a
         * leaked machine token can be traced to its session.
         */
        @Test
        void acceptedStart_writesTheStartOnTheAgentsAuditTrail() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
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
        /**
         * An agent that already has as many RUNNING runs as it may have is refused with a ConflictException of code
         * SKL_AGW_020. The run is neither started nor ended, so it stays QUEUED, and no ticket report, audit entry or
         * release read happens.
         */
        @Test
        void agentRunningAsManyRunsAsItMay_throws409AndLeavesTheRunQueued() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            when(agentRunRepository.countByAgentUserIdAndState(agentId, AgentRunState.RUNNING))
                    .thenReturn((long) new AgentRunProperties().getMaxBusyRunsPerAgent());

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_020"));
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, userAuditRecorder, releaseQueryService);
        }

        /**
         * When the ticket row is gone by the time the start locks it, the run is cancelled with the ticket-closed
         * reason and the start is refused with a ConflictException of code SKL_AGW_018, without reading the ticket,
         * reporting on it or writing an audit entry.
         */
        @Test
        void ticketRowGoneWhenLocked_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(false);
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_018"));
            verify(agentTicketReader, never()).findLive(organizationId, ticketId);
            verifyNoInteractions(agentRunTicketReporter, userAuditRecorder);
        }

        // A build serves the text the approver read the plan against, never a later edit of the ticket.
        /**
         * A queued BUILD run starts with an eight-hour deadline and the title, description and SHA-256 that the
         * approved plan's own run served, not the ticket's current text, the ticket moves to IN_PROGRESS, and the
         * agent's card shows the ticket as BUILDING.
         */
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
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            startsAndReloads(run, Duration.ofHours(8), "Old title", "Old description", planRun.getServedSha256());

            service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null);

            verify(agentRunTicketReporter).move(organizationId, ticketId, agentId, AgentRunConstant.STATUSES_LEFT_ON_START,
                    AgentTicketStage.IN_PROGRESS);
            verify(agentRunTicketReporter).reportPhase(organizationId, ticketId, agentId, AgentWorkPhase.BUILDING);
        }

        /**
         * A queued BUILD run whose plan's run no longer exists, so the text the plan was approved against cannot be
         * served, throws an IllegalStateException and neither starts the run nor reports on the ticket.
         */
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
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOf(IllegalStateException.class);
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A start by an agent for a queued run of another agent is refused with a ForbiddenException of code
         * SKL_AGW_001. No run is ended and nothing is reported on the ticket.
         */
        @Test
        void runOfAnotherAgent_throws403AndChangesNothing() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setAgentUserId(UUID.randomUUID());

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_001"));
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A start for a run that the calling agent's organization does not hold is refused with a NotFoundException of
         * code SKL_AGW_012, so an agent never reaches another organization's run.
         */
        @Test
        void runOfAnotherOrganization_throws404() {
            UUID runId = UUID.randomUUID();
            when(agentRunRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.start(agent(), runId, SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_012"));
        }

        /**
         * A caller without agent details, such as a person, is refused with a NotFoundException and no run is looked
         * up, because such a caller has no agent organization to find a run in.
         */
        @Test
        void callerWithoutAgentDetail_throws404WithoutLookup() {
            User person = User.builder().id(agentId).kind(UserKind.HUMAN).build();

            assertThatThrownBy(() -> service.start(person, UUID.randomUUID(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(agentRunRepository);
        }

        /**
         * A run in any state other than QUEUED refuses the start with a ConflictException of code SKL_AGW_017. No run
         * is ended and nothing is reported on the ticket.
         */
        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, names = "QUEUED", mode = EnumSource.Mode.EXCLUDE)
        void runNotQueued_throws409AndChangesNothing(AgentRunState state) {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setState(state);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_017"));
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        // A scheduled pickup and a refire start the same run: the conditional update lets one through.
        /**
         * When the conditional start updates no row, because another start of the same run came first, the start is
         * refused with a ConflictException of code SKL_AGW_017 that names the state read again, RUNNING, and the ticket
         * is not moved.
         */
        @Test
        void secondStartLosesTheRace_throws409AndMovesNoTicket() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            workflowsPublished();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            when(agentRunRepository.start(eq(run.getId()), eq(AgentRunState.QUEUED), eq(AgentRunState.RUNNING), eq(NOW),
                    any(), anyString(), anyString(), anyString(), anyString(), anyString(), any())).thenReturn(0);
            AgentRun winner = run(AgentRunKind.PLAN, AgentRunState.RUNNING);
            winner.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(winner));

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_017");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_STATE, AgentRunState.RUNNING.name());
                    });
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A start for a run whose ticket is DONE cancels the run with the ticket-closed reason and is refused with a
         * ConflictException of code SKL_AGW_018. The run is not started and nothing is reported on the ticket.
         */
        @Test
        void ticketMovedToDone_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.DONE, organizationId, agentId)));
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_018"));
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A start for a run whose agent is no longer assigned to the ticket cancels the run with the ticket-closed
         * reason and is refused with a ConflictException of code SKL_AGW_018.
         */
        @Test
        void agentNoLongerAssigned_cancelsTheRunAndThrows409() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, UUID.randomUUID())));
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_018"));
        }

        // The fired run held a slot of its agent; its cancel lets the agent's next queued run be fired.
        /**
         * A start for a fired run whose ticket is no longer live cancels the run with the ticket-closed reason, throws
         * a ConflictException and publishes a fire request for the agent.
         */
        @Test
        void ticketDeletedAfterTheFire_cancelsTheRunAndAsksForTheAgentsNextFire() {
            AgentRun run = queuedRun(AgentRunKind.PLAN);
            run.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());
            endsNow(run.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_CLOSED, 1);

            assertThatThrownBy(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null))
                    .isInstanceOf(ConflictException.class);
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        // The refusal of a run whose ticket closed must not roll its cancel back.
        /**
         * The Transactional annotation of the start method names exactly ConflictException under noRollbackFor, so a
         * refusal commits the cancel of a run whose ticket closed.
         */
        @Test
        void start_keepsItsWritesWhenItRefusesWithAConflict() throws NoSuchMethodException {
            Method start = AgentRunServiceImpl.class.getMethod("start", User.class, UUID.class, String.class,
                    String.class, Integer.class);

            Transactional transactional = start.getAnnotation(Transactional.class);

            assertThat(transactional).isNotNull();
            assertThat(transactional.noRollbackFor()).containsExactly(ConflictException.class);
        }

        /** Once the run session is required, another session than the fired one gets SKL_AGW_044 before any lock. */
        @Test
        @DisplayName("Once required, another session than the fired one is refused with SKL_AGW_044 before any lock")
        void anotherSessionThanTheFiredOneWhileRequired_answersConflictAndStartsNothing() {
            // Arrange
            // The setting requires the fired session, and the fire of a queued build run started session_01Fired.
            agentRunProperties.setRequireRunSession(true);
            AgentRun fired = queuedRun(AgentRunKind.BUILD);
            fired.setFiredSessionId("session_01Fired");

            // Act and assert: a plan session asks to start it and is refused with SKL_AGW_044.
            assertThatThrownBy(() -> service.start(agent(), fired.getId(), "cse_01Plan", SESSION_URL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_044"));

            // Assert: no lock was taken and nothing was started.
            verify(agentRunRepository, never()).lockFires(anyString());
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
            verifyNoInteractions(agentTicketLock);
        }

        /** While the run session is not required, another session than the fired one starts the run, as before. */
        @Test
        @DisplayName("While not required, another session than the fired one starts the run, as before")
        void anotherSessionThanTheFiredOneWhileNotRequired_startsTheRun() {
            // Arrange
            // The fire of a queued plan run started session_01Fired, and the setting is off, its default.
            AgentRun fired = queuedRun(AgentRunKind.PLAN);
            fired.setFiredSessionId("session_01Fired");
            // The ticket is live, assigned to the agent, and its workflow is released.
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            workflowsPublished();
            // The start of the run as cse_01Plan updates the row, which then reads RUNNING.
            when(agentRunRepository.start(eq(fired.getId()), any(), any(), any(), any(), eq("cse_01Plan"), any(),
                    any(), any(), any(), any())).thenReturn(1);
            AgentRun running = run(AgentRunKind.PLAN, AgentRunState.RUNNING);
            running.setId(fired.getId());
            when(agentRunRepository.findById(fired.getId())).thenReturn(Optional.of(running));

            // Act: another session asks to start the run.
            AgentRun startedRun = service.start(agent(), fired.getId(), "cse_01Plan", SESSION_URL, null);

            // Assert: the run is RUNNING.
            assertThat(startedRun.getState()).isEqualTo(AgentRunState.RUNNING);
        }

        /** The fired session reporting its id in the cloud form (cse_) starts the run while the check is required. */
        @Test
        @DisplayName("Once required, the fired session reporting its id in the cloud form starts the run")
        void firedSessionInItsCloudForm_startsTheRun() {
            // Arrange
            // The setting requires the fired session, and the fire of a queued plan run started session_01Fired.
            agentRunProperties.setRequireRunSession(true);
            AgentRun fired = queuedRun(AgentRunKind.PLAN);
            fired.setFiredSessionId("session_01Fired");
            // The ticket is live, assigned to the agent, and its workflow is released.
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId, agentId)));
            workflowsPublished();
            // The start of the run as cse_01Fired updates the row, which then reads RUNNING.
            when(agentRunRepository.start(eq(fired.getId()), any(), any(), any(), any(), eq("cse_01Fired"), any(),
                    any(), any(), any(), any())).thenReturn(1);
            AgentRun running = run(AgentRunKind.PLAN, AgentRunState.RUNNING);
            running.setId(fired.getId());
            when(agentRunRepository.findById(fired.getId())).thenReturn(Optional.of(running));

            // Act: the fired session asks to start the run with the id its VM holds.
            AgentRun startedRun = service.start(agent(), fired.getId(), "cse_01Fired", SESSION_URL, null);

            // Assert: the run is RUNNING.
            assertThat(startedRun.getState()).isEqualTo(AgentRunState.RUNNING);
        }

        // A queued duty run of the organization that a session may ask to start.
        private AgentRun aStoredDutyRun() {
            AgentRun dutyRun = aQueuedDutyRun();
            when(agentRunRepository.findByIdAndOrganizationId(dutyRun.getId(), organizationId))
                    .thenReturn(Optional.of(dutyRun));
            return dutyRun;
        }

        // The same run, which is still queued once the start holds its locks.
        private AgentRun aDutyRunStillQueuedUnderTheLock() {
            AgentRun dutyRun = aStoredDutyRun();
            when(agentRunRepository.findStateById(dutyRun.getId())).thenReturn(Optional.of(AgentRunState.QUEUED));
            return dutyRun;
        }

        // The duty wants the run, and its own repository releases the workflow it names.
        private void anActiveDutyWithAReleasedWorkflow(AgentRun dutyRun) {
            Duty duty = dutyOf(dutyRun, DutyStatus.ACTIVE, agentId);
            listed(dutyRepositoryOf(duty, DUTY_REMOTE, RepositoryStatus.ACTIVE));
            releasedIn(duty.getRepositoryId(), DUTY_WORKFLOW_PATH);
        }

        private Throwable refusalOfTheStart(AgentRun run) {
            return catchThrowable(() -> service.start(agent(), run.getId(), SESSION_ID, SESSION_URL, null));
        }

        private void assertRefusedWith(Throwable refusal, String errorCode) {
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo(errorCode));
        }

        private void assertNeverStarted() {
            verify(agentRunRepository, never()).start(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any());
        }

        private void assertNeverEnded() {
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("The run of an active duty starts with the duty deadline and no ticket text, locked as fire, duty, "
                + "run")
        void activeDuty_startsTheRunWithoutATicket() {
            // Arrange
            // An active duty wants the run and its workflow is released.
            AgentRun dutyRun = aDutyRunStillQueuedUnderTheLock();
            anActiveDutyWithAReleasedWorkflow(dutyRun);
            // The start stores the two hours a duty run may take and no ticket text.
            startsAndReloads(dutyRun, Duration.ofHours(2), null, null, null);

            // Act: the agent's session starts the run.
            AgentRun startedRun = service.start(agent(), dutyRun.getId(), SESSION_ID, SESSION_URL, null);

            // Assert
            // The run is running.
            assertThat(startedRun.getState()).isEqualTo(AgentRunState.RUNNING);
            // The duty is read only after its lock, and the run row is written last.
            InOrder order = inOrder(agentRunRepository, dutyQueryService);
            order.verify(agentRunRepository).lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyRun.getDutyId());
            order.verify(dutyQueryService).findDuty(organizationId, dutyRun.getDutyId());
            order.verify(agentRunRepository).start(eq(dutyRun.getId()), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any());
            // No ticket is locked or read.
            verifyNoInteractions(agentTicketLock, agentTicketReader);
        }

        @ParameterizedTest
        @CsvSource({
                "STOPPED, false, DUTY_STOPPED",
                "PAUSED, false, DUTY_CHANGED",
                "ACTIVE, true, DUTY_CHANGED",
                ", false, DUTY_CHANGED"
        })
        @DisplayName("A run its duty no longer wants is cancelled with the reason and refused with SKL_AGW_052, also "
                + "when the agent is busy")
        void dutyNoLongerWantsTheRun_cancelsItAndRefuses(DutyStatus status, boolean givenToAnotherAgent,
                String reason) {
            // Arrange
            // The duty was stopped, paused or given to another agent after the fire. Without a status it is gone.
            AgentRun dutyRun = aDutyRunStillQueuedUnderTheLock();
            UUID dutyAgentId = agentId;
            if (givenToAnotherAgent) {
                dutyAgentId = UUID.randomUUID();
            }
            if (status != null) {
                dutyOf(dutyRun, status, dutyAgentId);
            }
            // The agent already runs as many runs as it may, which must not keep the unwanted run queued.
            lenient().when(agentRunRepository.countByAgentUserIdAndState(agentId, AgentRunState.RUNNING))
                    .thenReturn((long) agentRunProperties.getMaxBusyRunsPerAgent());
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, reason, 1);

            // Act: the agent's session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: the session is told to stop, and the run was cancelled, never started and asks for no notice.
            assertRefusedWith(refusal, "SKL_AGW_052");
            verify(agentRunRepository).end(eq(dutyRun.getId()), eq(AgentRunState.CANCELLED), eq(reason), isNull(),
                    any(), any());
            assertNeverStarted();
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("The cancel of a fired duty run frees the agent for its next run")
        void firedRunOfAStoppedDuty_asksForTheAgentsNextFire() {
            // Arrange: a run was fired, and a person stopped its duty before the session asked to start it.
            AgentRun dutyRun = aDutyRunStillQueuedUnderTheLock();
            dutyRun.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            dutyOf(dutyRun, DutyStatus.STOPPED, agentId);
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_DUTY_STOPPED, 1);

            // Act: the agent's session asks to start the run.
            refusalOfTheStart(dutyRun);

            // Assert: the agent's next run is asked for.
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, names = "QUEUED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A duty run that is not queued is refused with SKL_AGW_017 before any lock")
        void dutyRunNotQueued_isRefused(AgentRunState state) {
            // Arrange: the run has started or ended before.
            AgentRun dutyRun = aStoredDutyRun();
            dutyRun.setState(state);

            // Act: the agent's session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: nothing is locked, ended or started.
            assertRefusedWith(refusal, "SKL_AGW_017");
            verify(agentRunRepository, never()).lockFires(anyString());
            assertNeverEnded();
            assertNeverStarted();
        }

        @Test
        @DisplayName("A run another session started while this start waited is refused with SKL_AGW_017 and goes on, "
                + "although its duty was stopped")
        void runStartedWhileTheStartWaited_isRefusedAndNotEnded() {
            // Arrange
            // The run was read as queued, and it is running once the locks are held.
            AgentRun dutyRun = aStoredDutyRun();
            when(agentRunRepository.findStateById(dutyRun.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            // A person stopped the duty meanwhile, which the refused start does not even read.
            lenient().when(dutyQueryService.findDuty(organizationId, dutyRun.getDutyId())).thenReturn(Optional.of(
                    Duty.builder().id(dutyRun.getDutyId()).agentUserId(agentId).status(DutyStatus.STOPPED).build()));

            // Act: the second session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: the run of the first session is left alone.
            assertRefusedWith(refusal, "SKL_AGW_017");
            assertNeverEnded();
            assertNeverStarted();
        }

        @Test
        @DisplayName("A duty run that leaves the queue just before it is written is refused with SKL_AGW_017")
        void dutyRunLeavesTheQueueBeforeTheWrite_isRefused() {
            // Arrange
            // The duty wants the run, but the run is no longer queued when it is written.
            AgentRun dutyRun = aDutyRunStillQueuedUnderTheLock();
            anActiveDutyWithAReleasedWorkflow(dutyRun);
            when(agentRunRepository.start(eq(dutyRun.getId()), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any())).thenReturn(0);
            // Read again, the run is running.
            AgentRun runOfTheFirstSession = run(AgentRunKind.DUTY, AgentRunState.RUNNING);
            when(agentRunRepository.findById(dutyRun.getId())).thenReturn(Optional.of(runOfTheFirstSession));

            // Act: the agent's session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: the start is refused and ends nothing.
            assertRefusedWith(refusal, "SKL_AGW_017");
            assertNeverEnded();
        }

        @Test
        @DisplayName("The duty run of another agent is refused with SKL_AGW_001 before any lock")
        void dutyRunOfAnotherAgent_isForbidden() {
            // Arrange: the run belongs to another agent of the organization.
            AgentRun dutyRun = aStoredDutyRun();
            dutyRun.setAgentUserId(UUID.randomUUID());

            // Act: the agent's session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: the start is forbidden, and nothing is locked or ended.
            assertThat(refusal).isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_001"));
            verify(agentRunRepository, never()).lockFires(anyString());
            verifyNoInteractions(dutyQueryService);
            assertNeverEnded();
        }

        @Test
        @DisplayName("Once required, another session than the fired one is refused a duty run with SKL_AGW_044 before "
                + "any lock")
        void anotherSessionStartsTheDutyRunWhileRequired_isRefused() {
            // Arrange: only the fired session may start a run, and the fire of the run started another session.
            agentRunProperties.setRequireRunSession(true);
            AgentRun dutyRun = aStoredDutyRun();
            dutyRun.setFiredSessionId("session_01Fired");

            // Act: another session of the agent asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: the run waits for its own session, and nothing is locked.
            assertRefusedWith(refusal, "SKL_AGW_044");
            verify(agentRunRepository, never()).lockFires(anyString());
            verifyNoInteractions(dutyQueryService);
            assertNeverEnded();
        }

        @Test
        @DisplayName("A duty run whose workflow is not released ends as failed, and SKL_AGW_026 names that workflow")
        void dutyWorkflowNotReleased_failsTheRunAndNamesTheWorkflow() {
            // Arrange: the release of the duty's repository delivers another workflow only.
            AgentRun dutyRun = aDutyRunStillQueuedUnderTheLock();
            Duty duty = dutyOf(dutyRun, DutyStatus.ACTIVE, agentId);
            listed(dutyRepositoryOf(duty, DUTY_REMOTE, RepositoryStatus.ACTIVE));
            releasedIn(duty.getRepositoryId(), ".agents/workflows/other-workflow.md");
            endsNow(dutyRun.getId(), AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, 1);

            // Act: the agent's session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert
            // The refusal names the workflow of the duty.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_026");
                assertThat(exception.getErrorValues())
                        .containsEntry(AgentWorkflowConstant.FIELD_WORKFLOW, "sample-workflow");
            });
            // The run ended as failed and never started.
            verify(agentRunRepository).end(eq(dutyRun.getId()), eq(AgentRunState.FAILED),
                    eq(AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED), isNull(), any(), any());
            assertNeverStarted();
            // The named person is to be told that the run never started.
            verify(applicationEventPublisher).publishEvent(noticeOf(dutyRun, AgentDutyRunFailure.NEVER_STARTED));
            // The start locks the duty, and so does the failed end, in the same transaction.
            verify(dutyQueryService, times(2)).lockDuty(organizationId, dutyRun.getDutyId());
        }

        @Test
        @DisplayName("A duty run of a busy agent is refused with SKL_AGW_020 and stays queued")
        void busyAgentWithAWantedDutyRun_leavesTheRunQueued() {
            // Arrange: the duty wants the run, and the agent already runs as many runs as it may.
            AgentRun dutyRun = aDutyRunStillQueuedUnderTheLock();
            dutyOf(dutyRun, DutyStatus.ACTIVE, agentId);
            when(agentRunRepository.countByAgentUserIdAndState(agentId, AgentRunState.RUNNING))
                    .thenReturn((long) agentRunProperties.getMaxBusyRunsPerAgent());

            // Act: the agent's session asks to start the run.
            Throwable refusal = refusalOfTheStart(dutyRun);

            // Assert: the run is neither ended nor started.
            assertRefusedWith(refusal, "SKL_AGW_020");
            assertNeverEnded();
            assertNeverStarted();
        }
    }

    @Nested
    @DisplayName("Finishing an agent run")
    class Finish {

        private static final String PLAN_REPOSITORY = "korurlabs/sandbox";
        private static final String GITHUB_REPOSITORY = "korurlabs/Sandbox";
        private static final int NUMBER = 42;
        private static final String PULL_REQUEST_URL = "https://github.com/korurlabs/sandbox/pull/42";
        private static final String GITHUB_URL = "https://github.com/korurlabs/Sandbox/pull/42";
        private static final String BRANCH = AgentRunConstant.BRANCH_PREFIX + "kzn-7";
        private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
        private static final String AUTHOR_LOGIN = "kazan-agent";
        private static final String[] FILE_SCOPE = {"backend/src/main/java", "frontend/apps/web"};

        private final UUID planId = UUID.randomUUID();

        private AgentRun runningBuild() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            run.setPlanId(planId);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(
                    AgentPlanVersion.builder().id(planId).repositoryFullName(PLAN_REPOSITORY).fileScope(FILE_SCOPE)
                            .build()));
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
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
        }

        private void githubHasThePullRequest(String headBranch, String headRepository) {
            githubListsTheRepository();
            when(githubClient.getPullRequest(GITHUB_REPOSITORY, NUMBER)).thenReturn(Optional.of(
                    new GithubPullRequestPayload(NUMBER, TITLE, GithubPullRequestState.OPEN, AUTHOR_LOGIN, "MEMBER",
                            NOW, GITHUB_URL, headBranch, "main", HEAD_SHA, headRepository, null, "main", null, null,
                            null, List.of())));
        }

        private void assertNothingStoredAndRunNotEnded() {
            verify(agentPullRequestRepository, never()).saveAndFlush(any());
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * A RUNNING BUILD run that reports an open pull request of its own branch reads it from GitHub before it locks
         * the ticket row, then stores the link and ends the run SUCCEEDED. The link holds the organization, the ticket,
         * the plan, the run, the repository as the GitHub installation spells it (korurlabs/Sandbox, not the URL's
         * korurlabs/sandbox), the number, GitHub's URL, the head branch and commit, the author and the state OPEN. The
         * finish answers with the stored run without its session link and requests a fire for the agent.
         */
        @Test
        void finish_buildRunWithPullRequestOfItsBranch_linksThePullRequestAsGithubSpellsTheRepository() {
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom(BRANCH);
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.SUCCEEDED, planId, null, null, false, null, run.getCreatedAt(), null, null, NOW, null, null, null);
            when(agentRunMapper.toNextResponse(run)).thenReturn(response);

            AgentRunResponse result = service.finish(agent(), run.getId(),
                    new AgentRunFinishRequest(PULL_REQUEST_URL));

            assertThat(result).isEqualTo(response);
            verify(agentRunMapper, never()).toResponse(any());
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

        @Test
        @DisplayName("A linked pull request is announced with GitHub's ID of the repository and the plan's file scope, "
                + "so the ticket app shares it for review in the agent's name")
        void buildRunWithPullRequestOfItsBranch_announcesTheLinkForSharing() {
            // Arrange
            // A RUNNING BUILD run reports an open pull request of its own branch, which GitHub knows.
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom(BRANCH);
            // The run ends SUCCEEDED once the link is stored, and is read back for the answer.
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));

            // Act: the run finishes with the pull request's URL.
            service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL));

            // Assert: the link is announced with the repository as GitHub spells it, its GitHub ID and the file scope,
            // and the agent's card shows that the pull request is open.
            verify(applicationEventPublisher).publishEvent(new AgentPullRequestLinkedEvent(organizationId, agentId,
                    ticketId, GITHUB_REPOSITORY, 2L, NUMBER, List.of(FILE_SCOPE)));
            verify(agentRunTicketReporter).reportPhase(organizationId, ticketId, agentId, AgentWorkPhase.PR_OPEN);
        }

        // A number of ten digits or more would overflow the int it is parsed into, so the URL pattern refuses it
        // as a malformed URL before the parse, and GitHub is never asked.
        /**
         * A pull request URL whose number has ten or more digits is refused with a ValidationException of code
         * SKL_AGW_003. GitHub is never called, no link is stored, the run is not ended and no event is published.
         */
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
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_003"));
            verifyNoInteractions(githubClient);
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * When the GitHub integration is not enabled for the run's organization, the finish is refused with a
         * NotFoundException of code SKL_AGW_040 before the pull request is read. No link is stored and the run is not
         * ended.
         */
        @Test
        void finish_organizationDoesNotOwnTheGithubIntegration_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_040"));
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * When the GitHub installation does not list the plan's repository, the finish is refused with a
         * NotFoundException of code SKL_AGW_041 before the pull request is read. No link is stored and the run is not
         * ended, so a build never links work outside the GitHub organization.
         */
        @Test
        void finish_repositoryOutsideTheGithubOrganization_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);
            when(githubClient.listRepositories())
                    .thenReturn(List.of(new GithubRepositoryPayload(1L, "korurlabs/other", false)));

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_041"));
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * An open pull request whose head branch is not the run's branch refuses the finish with a ValidationException
         * of code SKL_AGW_005. No link is stored and the run is not ended.
         */
        @Test
        void finish_pullRequestFromAnotherBranch_throwsValidationAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom("feature/made-by-hand");

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_005"));
            assertNothingStoredAndRunNotEnded();
        }

        // Anyone who can read the repository can fork it and push a branch with the run's name.
        /**
         * A pull request from a fork whose branch has the run's branch name refuses the finish with a
         * ForbiddenException of code SKL_AGW_002. No link is stored and the run is not ended.
         */
        @Test
        void finish_pullRequestFromAForkWithTheRunsBranchName_throwsForbiddenAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequest(BRANCH, "outsider/sandbox");

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_002"));
            assertNothingStoredAndRunNotEnded();
        }

        // GitHub answers a null head repository once the fork the pull request came from is deleted.
        /**
         * A pull request for which GitHub answers no head repository refuses the finish with a ForbiddenException of
         * code SKL_AGW_002, as a fork does. No link is stored and the run is not ended.
         */
        @Test
        void finish_pullRequestWithoutHeadRepository_throwsForbiddenAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequest(BRANCH, null);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_002"));
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * When the GitHub call for the pull request fails with a BadGatewayException, the finish rethrows that same
         * exception. No link is stored and the run is not ended, so it stays RUNNING for the session to finish again.
         */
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
                    new GithubPullRequestPayload(NUMBER, TITLE, state, AUTHOR_LOGIN, "MEMBER", NOW, GITHUB_URL, BRANCH,
                            "main", HEAD_SHA, GITHUB_REPOSITORY, null, "main", null, null, null, List.of())));
        }

        // A merged pull request leaves the ticket IN_PROGRESS with nothing to review or watch.
        /**
         * A merged pull request refuses the finish with a NotFoundException of code SKL_AGW_013 that names the state
         * MERGED. No link is stored, the run is not ended and the ticket row is never locked.
         */
        @Test
        void finish_pullRequestMerged_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequestIn(GithubPullRequestState.MERGED);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_013");
                        assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_STATE, "MERGED");
                    });
            assertNothingStoredAndRunNotEnded();
            verify(agentTicketLock, never()).lock(any(), any());
        }

        /**
         * A closed pull request refuses the finish with a NotFoundException of code SKL_AGW_013 that names the state
         * CLOSED. No link is stored and the run is not ended, because only an open pull request is linked.
         */
        @Test
        void finish_pullRequestClosed_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            githubHasThePullRequestIn(GithubPullRequestState.CLOSED);

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_013");
                        assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_STATE, "CLOSED");
                    });
            assertNothingStoredAndRunNotEnded();
        }

        // GitHub counts a draft as open; the session may open its pull request as a draft.
        /**
         * A draft pull request of the run's branch is linked with the state OPEN.
         */
        @Test
        void finish_draftPullRequest_linksItAsOpen() {
            AgentRun run = runningBuild();
            githubHasThePullRequestIn(GithubPullRequestState.DRAFT);
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            when(agentRunMapper.toNextResponse(run)).thenReturn(new AgentRunResponse(run.getId(), ticketId,
                    agentId, null, AgentRunKind.BUILD, AgentRunState.SUCCEEDED, planId, null, null, false, null,
                    run.getCreatedAt(), null, null, NOW, null, null, null));

            service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL));

            ArgumentCaptor<AgentPullRequest> stored = ArgumentCaptor.forClass(AgentPullRequest.class);
            verify(agentPullRequestRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getState()).isEqualTo(AgentPullRequestState.OPEN);
        }

        /**
         * The finish links the pull request with its head on record as not checked. Skills has not read the files of
         * the head the run finished on, so the push allowance refuses the agent's next push as HEAD_NOT_CHECKED until
         * a sweep has read that head on GitHub and cleared the record. Without it, the first push could add and
         * then remove agent configuration with no check of the linked head.
         */
        @Test
        void finish_linksThePullRequest_withItsHeadOnRecordAsNotChecked() {
            // Arrange: a running build run whose branch has an open pull request on GitHub at HEAD_SHA.
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom(BRANCH);
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            when(agentRunMapper.toNextResponse(run)).thenReturn(new AgentRunResponse(run.getId(), ticketId,
                    agentId, null, AgentRunKind.BUILD, AgentRunState.SUCCEEDED, planId, null, null, false, null,
                    run.getCreatedAt(), null, null, NOW, null, null, null));

            // Act
            service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL));

            // Assert: the stored link names the head GitHub showed both as its head and as the head not checked yet,
            // which is what the push allowance refuses on.
            ArgumentCaptor<AgentPullRequest> stored = ArgumentCaptor.forClass(AgentPullRequest.class);
            verify(agentPullRequestRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getHeadSha()).isEqualTo(HEAD_SHA);
            assertThat(stored.getValue().getNotCheckedHeadSha()).isEqualTo(HEAD_SHA);
        }

        /**
         * A pull request that GitHub does not find refuses the finish with a NotFoundException of code SKL_AGW_042. No
         * link is stored and the run is not ended, so a link is never stored from the URL alone.
         */
        @Test
        void finish_pullRequestGithubDoesNotKnow_throwsNotFoundAndStoresNothing() {
            AgentRun run = runningBuild();
            githubListsTheRepository();
            when(githubClient.getPullRequest(GITHUB_REPOSITORY, NUMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_042"));
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * When storing the link hits the unique constraint on repository and number, because the pull request is linked
         * already, the finish is refused with a ConflictException of code SKL_AGW_025 and the run is not ended.
         */
        @Test
        void finish_pullRequestLinkedAlready_throwsConflictAndDoesNotEndTheRun() {
            AgentRun run = runningBuild();
            githubHasThePullRequestFrom(BRANCH);
            when(agentPullRequestRepository.saveAndFlush(any(AgentPullRequest.class)))
                    .thenThrow(violationOf("agent_pull_requests_repository_full_name_number_uk"));

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_025"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
        }

        private AgentRun runningBuildWithoutPlanRead() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            run.setPlanId(planId);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            return run;
        }

        private void endsSucceeded(AgentRun run) {
            when(agentRunRepository.endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW)).thenReturn(1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
        }

        /**
         * A RUNNING BUILD run on a DRILL ticket that reports no pull request ends SUCCEEDED without asking GitHub or
         * storing a link, and then, under the ticket row, asks the ticket app to move the ticket from TODO or
         * IN_PROGRESS to IN_REVIEW in the agent's name, for a person to check the drill and close it.
         */
        @Test
        void finish_drillBuildWithoutPullRequest_endsSucceededAndMovesTheTicketToReview() {
            AgentRun run = runningBuildWithoutPlanRead();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(drillTicket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            endsSucceeded(run);

            service.finish(agent(), run.getId(), new AgentRunFinishRequest(null));

            verifyNoInteractions(githubClient);
            verify(agentPullRequestRepository, never()).saveAndFlush(any());
            InOrder order = inOrder(agentTicketLock, agentRunRepository, agentRunTicketReporter);
            order.verify(agentTicketLock).lock(any(), eq(ticketId));
            order.verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW);
            order.verify(agentRunTicketReporter).move(organizationId, ticketId, agentId,
                    Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_PROGRESS), AgentTicketStage.IN_REVIEW);
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        /**
         * An incident worked by a playbook is answered by running the playbook's runbooks, not by a code change: a
         * RUNNING BUILD run that reports no pull request ends SUCCEEDED without asking GitHub, and the ticket moves to
         * IN_REVIEW in the agent's name for a person to check the response.
         */
        @Test
        void finish_incidentWithPlaybookBuildWithoutPullRequest_endsSucceededAndMovesTheTicketToReview() {
            AgentRun run = runningBuildWithoutPlanRead();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(incidentWithPlaybook(AgentTicketStage.IN_PROGRESS, agentId)));
            endsSucceeded(run);

            service.finish(agent(), run.getId(), new AgentRunFinishRequest(null));

            verifyNoInteractions(githubClient);
            verify(agentPullRequestRepository, never()).saveAndFlush(any());
            verify(agentRunTicketReporter).move(organizationId, ticketId, agentId,
                    Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_PROGRESS), AgentTicketStage.IN_REVIEW);
        }

        /**
         * A drill's build run that finished without a pull request stays SUCCEEDED when the reviewer then moves the
         * ticket to DONE: the close cancels only the ticket's QUEUED and RUNNING runs, so the finished run is never
         * read for a cancel and no run ends CANCELLED.
         */
        @Test
        void finish_drillBuildWithoutPullRequestThenReviewerMovesToDone_runStaysSucceeded() {
            AgentRun run = runningBuildWithoutPlanRead();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(drillTicket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            endsSucceeded(run);
            service.finish(agent(), run.getId(), new AgentRunFinishRequest(null));
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of());

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DONE);

            assertThat(AgentRunConstant.OPEN_STATES).doesNotContain(AgentRunState.SUCCEEDED);
            verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW);
            verify(agentRunRepository, never()).end(any(), eq(AgentRunState.CANCELLED), any(), any(), any(), any());
            verify(agentRunRepository, never()).endAndClear(any(), eq(AgentRunState.CANCELLED), any(), any(), any(),
                    any());
        }

        /**
         * A RUNNING BUILD run on a ticket that is not a drill must still report its pull request: a finish without one
         * is refused with a ValidationException of code SKL_AGW_010, before GitHub is asked or any row is locked, and
         * the run stays RUNNING with nothing stored and the ticket not moved.
         */
        @Test
        void finish_buildWithoutPullRequestOnAnotherTicketType_throwsValidationAndStoresNothing() {
            AgentRun run = runningBuildWithoutPlanRead();
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(null)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_010"));
            verifyNoInteractions(githubClient, agentTicketLock, agentRunTicketReporter);
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * A RUNNING BUILD run whose ticket is gone counts as no drill: a finish without a pull request is refused with
         * SKL_AGW_010 and the run stays RUNNING.
         */
        @Test
        void finish_buildWithoutPullRequestOnTicketGone_throwsValidationAndStoresNothing() {
            AgentRun run = runningBuildWithoutPlanRead();
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.finish(agent(), run.getId(), new AgentRunFinishRequest(null)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_010"));
            verifyNoInteractions(agentRunTicketReporter);
            assertNothingStoredAndRunNotEnded();
        }

        /**
         * A RUNNING BUILD run on a DRILL ticket that does report a pull request finishes as any build run: the pull
         * request is read from GitHub and linked, the run ends SUCCEEDED, and the finish moves no ticket, since the
         * pull request's CI does.
         */
        @Test
        void finish_drillBuildWithPullRequest_linksThePullRequestAndMovesNoTicket() {
            AgentRun run = runningBuild();
            githubHasThePullRequest(BRANCH, GITHUB_REPOSITORY);
            lenient().when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(drillTicket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            endsSucceeded(run);

            service.finish(agent(), run.getId(), new AgentRunFinishRequest(PULL_REQUEST_URL));

            verify(agentPullRequestRepository).saveAndFlush(any());
            verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.SUCCEEDED, null, null,
                    AgentRunConstant.RUNNING_STATES, NOW);
            verify(applicationEventPublisher).publishEvent(new AgentPullRequestLinkedEvent(organizationId, agentId,
                    ticketId, GITHUB_REPOSITORY, 2L, NUMBER, List.of(FILE_SCOPE)));
            verify(agentRunTicketReporter, never()).move(any(), any(), any(), any(), any());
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

        /**
         * A session's fail of its own RUNNING BUILD run ends the run FAILED with the reason and detail and reports the
         * end on the ticket in the agent's name, with the comment that names the kind, the reason and the session URL.
         * It answers with the stored run without its session link and requests a fire for the agent, whose slot the
         * run freed.
         */
        @Test
        void fail_runningRun_endsItFailedMovesTheTicketBackAndCommentsInTheAgentsName() {
            User agent = agent();
            AgentRun run = runningRunOf(agentId);
            endsAsFailed(run, 1);
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.FAILED, null, null, null, false, REASON, run.getCreatedAt(), null, null, NOW, null, null, null);
            when(agentRunMapper.toNextResponse(run)).thenReturn(response);

            AgentRunResponse result = service.fail(agent, run.getId(), new AgentRunFailRequest(REASON, DETAIL));

            assertThat(result).isEqualTo(response);
            verify(agentRunMapper, never()).toResponse(any());
            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_RUN_FAILED, AgentRunKind.BUILD, REASON, SESSION_URL));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
        }

        // One agent's session must never end another agent's run.
        /**
         * A fail by an agent for a RUNNING run of another agent is refused with a ForbiddenException of code
         * SKL_AGW_001. The run is not ended, nothing is reported on the ticket and no fire is requested.
         */
        @Test
        void fail_runOfAnotherAgent_throwsForbiddenAndEndsNothing() {
            AgentRun run = runningRunOf(UUID.randomUUID());

            assertThatThrownBy(() -> service.fail(agent(), run.getId(), new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_001"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        /**
         * A fail called by a person, who has no agent organization, is refused with a NotFoundException of code
         * SKL_AGW_012 without reading any run or reporting on a ticket.
         */
        @Test
        void fail_callerIsAPerson_throwsNotFoundAndReadsNoRun() {
            assertThatThrownBy(() -> service.fail(person(), UUID.randomUUID(),
                    new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_012"));
            verifyNoInteractions(agentRunRepository, agentRunTicketReporter);
        }

        /**
         * A fail for a run that is still QUEUED is refused with a ConflictException of code SKL_AGW_019. The run is not
         * ended and nothing is reported on the ticket, because only a RUNNING run can be failed by its session.
         */
        @Test
        void fail_queuedRun_throwsConflictAndEndsNothing() {
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.fail(agent(), run.getId(), new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_019"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(agentRunTicketReporter);
        }

        // A person's cancel can end the run between the read and the end; that end stands.
        /**
         * When the FAILED end updates no row because the run was cancelled meanwhile, the fail is refused with a
         * ConflictException of code SKL_AGW_019. Nothing is reported on the ticket and no fire is requested.
         */
        @Test
        void fail_runEndedMeanwhile_throwsConflictAndReportsNothing() {
            AgentRun run = runningRunOf(agentId);
            endsAsFailed(run, 0);
            AgentRun cancelled = run(AgentRunKind.BUILD, AgentRunState.CANCELLED);
            cancelled.setId(run.getId());
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(cancelled));

            assertThatThrownBy(() -> service.fail(agent(), run.getId(), new AgentRunFailRequest(REASON, DETAIL)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_019"));
            verifyNoInteractions(agentRunTicketReporter, applicationEventPublisher);
        }

        // A fail writes the ticket after the run; a ticket change that cancels runs takes the ticket row
        // first, so a fail that ended the run before taking that row would deadlock with it.
        /**
         * A fail of a RUNNING run locks the ticket row first, then ends the run FAILED, then reports the end on the
         * ticket, in that order.
         */
        @Test
        void fail_runningRun_locksTheTicketRowBeforeEndingTheRunAndMovingTheTicket() {
            User agent = agent();
            AgentRun run = runningRunOf(agentId);
            endsAsFailed(run, 1);
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            when(agentRunMapper.toNextResponse(run)).thenReturn(new AgentRunResponse(run.getId(), ticketId,
                    agentId, null, AgentRunKind.BUILD, AgentRunState.FAILED, null, SESSION_URL, null, false, REASON,
                    run.getCreatedAt(), null, null, NOW, null, null, null));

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

        private final UUID planId = UUID.randomUUID();

        private AgentTicketView ticketWith(AgentTicketStage status, UUID... assigneeIds) {
            AgentTicketView ticket = ticket(status, organizationId, assigneeIds);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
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

        /**
         * A retry of a failed build queues a new BUILD run for the same agent on the plan a person approved,
         * never without one, and asks for a fire.
         */
        @Test
        void retry_failedBuildRun_queuesABuildOnTheSameApprovedPlanAndAsksForAFire() {
            User person = person();
            AgentTicketView ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            noOpenRun();
            planApproved();
            ownerFires();
            storesTheRun();

            service.retry(person, organizationId, ticket.boardId(), ticketId);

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
            verify(agentRunRepository, never()).countByTicketIdAndKindAndCreatedAtAfter(any(), any(), any());
        }

        /**
         * A retry by a person who is neither an ADMIN nor the owner of the last run's agent rethrows the access check's
         * ForbiddenException, because a retry spends that owner's session usage. No run is stored, no ticket row is
         * locked and no fire is requested.
         */
        @Test
        void retry_neitherAdminNorOwnerOfTheRunsAgent_throwsForbiddenAndQueuesNothing() {
            User person = person();
            AgentTicketView ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));

            assertThatThrownBy(() -> service.retry(person, organizationId, ticket.boardId(), ticketId))
                    .isSameAs(refused);
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(agentTicketLock, applicationEventPublisher);
        }

        /**
         * A retry for a ticket of another organization, which the ticket app reads as unknown in the caller's
         * organization, is refused with a NotFoundException of code SKL_AGW_039 before the access check runs. No ticket
         * row is locked and no fire is requested.
         */
        @Test
        void retry_ticketOfAnotherOrganization_throwsNotFoundBeforeTheAccessCheck() {
            User person = person();
            AgentTicketView foreign = ticket(AgentTicketStage.IN_REVIEW, UUID.randomUUID(), agentId);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.retry(person, organizationId, foreign.boardId(), ticketId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_039"));
            verifyNoInteractions(userAccessHelper, agentTicketLock, applicationEventPublisher);
        }

        // A run spends its owner's session usage, so only a person starts one again.
        /**
         * A retry called by an agent rethrows the agent guard's ForbiddenException. No access check, ticket lock, run
         * read or fire request happens.
         */
        @Test
        void retry_byAnAgent_throwsForbiddenAndQueuesNothing() {
            User agent = agent();
            ForbiddenException refused = refusedAsAgent(agent);

            assertThatThrownBy(() -> service.retry(agent, organizationId, UUID.randomUUID(), ticketId))
                    .isSameAs(refused);
            verifyNoInteractions(userAccessHelper, agentTicketLock, agentRunRepository,
                    applicationEventPublisher);
        }

        /**
         * A retry of a failed PLAN run on a ticket that had three plan runs in the last 24 hours is refused with a
         * TooManyRequestsException. No run is stored and no fire is requested.
         */
        @Test
        void retry_planRunOverTheDailyLimit_throwsTooManyRequestsAndQueuesNothing() {
            AgentTicketView ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.PLAN, AgentRunState.FAILED);
            noOpenRun();
            ownerFires();
            Instant since = NOW.minus(Duration.ofHours(24));
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN, since))
                    .thenReturn(3L);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, since)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.boardId(), ticketId))
                    .isInstanceOf(TooManyRequestsException.class);
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * A retry of a failed BUILD run whose plan is no longer approved is refused with a ConflictException of code
         * SKL_AGW_023, because work after a plan is built only on a plan a person approved. No run is stored and no
         * fire is requested.
         */
        @Test
        void retry_buildRunWhosePlanLostItsApproval_throwsConflictAndQueuesNothing() {
            AgentTicketView ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            noOpenRun();
            when(agentPlanReader.findApproved(planId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.boardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_023"));
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * A retry on a ticket that still has a QUEUED or RUNNING run is refused with a ConflictException of code
         * SKL_AGW_016 and no run is stored, so a ticket never has two open runs.
         */
        @Test
        void retry_openRunOnTheTicket_throwsConflictAndQueuesNothing() {
            AgentTicketView ticket = ticketWith(AgentTicketStage.TODO, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.boardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_016"));
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        /**
         * A retry when the ticket's newest run SUCCEEDED is refused with a ConflictException of code SKL_AGW_023 and no
         * run is stored.
         */
        @Test
        void retry_lastRunSucceeded_throwsConflictAndQueuesNothing() {
            AgentTicketView ticket = ticketWith(AgentTicketStage.IN_REVIEW, agentId);
            lastRun(AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
            noOpenRun();

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.boardId(), ticketId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_023"));
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        /**
         * A retry of a failed BUILD run whose agent is no longer assigned to the ticket is refused with a
         * ValidationException of code SKL_AGW_011. The routine service is not asked for a firing owner and no run is
         * stored.
         */
        @Test
        void retry_agentNoLongerAssigned_throwsValidationAndQueuesNothing() {
            AgentTicketView ticket = ticketWith(AgentTicketStage.TODO);
            lastRun(AgentRunKind.BUILD, AgentRunState.FAILED);
            noOpenRun();
            planApproved();

            assertThatThrownBy(() -> service.retry(person(), organizationId, ticket.boardId(), ticketId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_011"));
            verifyNoInteractions(agentRoutineService);
            verify(agentRunRepository, never()).saveAndFlush(any());
        }

        /**
         * A retry that names a board the ticket is not on is refused with a NotFoundException of code SKL_AGW_039
         * without reading any run, so a request never reaches a ticket through another board.
         */
        @Test
        void retry_ticketOfAnotherBoard_throwsNotFoundAndReadsNoRun() {
            ticketWith(AgentTicketStage.TODO, agentId);

            assertThatThrownBy(() -> service.retry(person(), organizationId, UUID.randomUUID(), ticketId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_039"));
            verifyNoInteractions(agentRunRepository);
        }
    }

    @Nested
    class CancelByUser {

        private UUID boardOfTheTicket() {
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
            return ticket.boardId();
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

        /**
         * A person's cancel of a RUNNING run passes the agent guard and the ADMIN or agent owner check, locks the
         * ticket row before it ends the run CANCELLED with the cancelled-by-user reason and answers with the stored
         * run. The ticket is neither moved nor commented on, and a fire is requested for the agent, whose slot the run
         * freed.
         */
        @Test
        void cancelByUser_runningRun_cancelsItKeepsTheTicketAndAsksForTheAgentsNextFire() {
            User person = person();
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.RUNNING);
            endsAsCancelled(run, 1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.CANCELLED, null, null, null, false, null, run.getCreatedAt(), null, null, NOW, null, null, null);
            when(agentRunMapper.toResponse(run)).thenReturn(response);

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

        /**
         * A person's cancel of a QUEUED run that was never fired answers with the cancelled run and requests no fire,
         * because the run held none of the agent's slots.
         */
        @Test
        void cancelByUser_queuedRunNotFired_cancelsItAndAsksForNoFire() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.QUEUED);
            endsAsCancelled(run, 1);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
            AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, null, AgentRunKind.BUILD,
                    AgentRunState.CANCELLED, null, null, null, false, null, run.getCreatedAt(), null, null, NOW, null, null, null);
            when(agentRunMapper.toResponse(run)).thenReturn(response);

            AgentRunResponse result = service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId());

            assertThat(result).isEqualTo(response);
            verifyNoInteractions(applicationEventPublisher);
        }

        // The end applies only to a QUEUED or RUNNING run, so a run that already ended keeps its end.
        /**
         * A person's cancel of a run that already SUCCEEDED, so the conditional end updates no row, is refused with a
         * ConflictException of code SKL_AGW_019. No other end is written and no fire is requested.
         */
        @Test
        void cancelByUser_runEndedAlready_throwsConflictAndKeepsItsEnd() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.SUCCEEDED);
            endsAsCancelled(run, 0);
            when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId()))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_019"));
            verify(agentRunRepository).endAndClear(run.getId(), AgentRunState.CANCELLED,
                    AgentRunConstant.REASON_CANCELLED_BY_USER, null, AgentRunConstant.OPEN_STATES, NOW);
            verify(agentRunRepository, never()).end(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * A cancel by a person who is neither an ADMIN nor the owner of the run's agent rethrows the access check's
         * ForbiddenException. The run is not ended, no ticket row is locked and no fire is requested.
         */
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

        /**
         * A cancel called by an agent rethrows the agent guard's ForbiddenException. No access check, run read or fire
         * request happens.
         */
        @Test
        void cancelByUser_byAnAgent_throwsForbiddenAndCancelsNothing() {
            User agent = agent();
            ForbiddenException refused = refusedAsAgent(agent);

            assertThatThrownBy(() -> service.cancelByUser(agent, organizationId, UUID.randomUUID(), ticketId,
                    UUID.randomUUID())).isSameAs(refused);
            verifyNoInteractions(userAccessHelper, agentRunRepository, applicationEventPublisher);
        }

        /**
         * A cancel that names a run of another ticket than the request's is refused with a NotFoundException of code
         * SKL_AGW_012. The run is not ended and no fire is requested.
         */
        @Test
        void cancelByUser_runOfAnotherTicket_throwsNotFoundAndCancelsNothing() {
            UUID boardId = boardOfTheTicket();
            AgentRun run = storedRun(AgentRunState.RUNNING);
            run.setTicketId(UUID.randomUUID());

            assertThatThrownBy(() -> service.cancelByUser(person(), organizationId, boardId, ticketId, run.getId()))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_012"));
            verify(agentRunRepository, never()).endAndClear(any(), any(), any(), any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class Cancel {

        /**
         * Cancelling the open runs of removed agents cancels the QUEUED run of the removed agent with the given reason
         * and leaves the open run of another agent alone. No fire is requested, because neither run was fired.
         */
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

        /**
         * Cancelling a ticket's open runs ends its RUNNING run CANCELLED with the given reason and requests a fire for
         * the agent, whose slot the run freed.
         */
        @Test
        void cancelOpenRuns_runningRun_cancelsItAndAsksForTheAgentsNextFire() {
            AgentRun running = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(running));
            endsNow(running.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DONE, 1);

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DONE);

            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        /**
         * Both cancelOpenRuns and cancelOpenRunsOf lock the ticket row before they read the ticket's open runs, the
         * order a start keeps, so a ticket change and a start never deadlock.
         */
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

        /**
         * When the cancel of a RUNNING run updates no row because the run ended meanwhile, that earlier end stands and
         * no fire is requested.
         */
        @Test
        void cancelOpenRuns_runEndedMeanwhile_keepsThatEndAndAsksForNothing() {
            AgentRun running = run(AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(running));
            endsNow(running.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_TICKET_DELETED, 0);

            service.cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DELETED);

            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * A ticket without open runs ends no run, claims no run and requests no fire.
         */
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
    @DisplayName("Cancelling the open runs of a duty")
    class CancelOpenRunsOfDuty {

        @Test
        @DisplayName("The duty is locked before its open runs are read, the order a start and a finish keep, and no "
                + "agent's fire lock is taken, which a start holds while it waits for the duty")
        void openRuns_areReadOnlyAfterTheDutyIsLocked() {
            // Arrange: a duty without open runs.
            UUID dutyId = UUID.randomUUID();
            when(agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyId,
                    AgentRunConstant.OPEN_STATES)).thenReturn(List.of());

            // Act: the open runs of the stopped duty are cancelled.
            service.cancelOpenRunsOfDuty(organizationId, dutyId, AgentRunConstant.REASON_DUTY_STOPPED);

            // Assert
            // The duty is locked first and its runs are read second.
            InOrder order = inOrder(dutyQueryService, agentRunRepository);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyId);
            order.verify(agentRunRepository).findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyId,
                    AgentRunConstant.OPEN_STATES);
            // No fire lock is taken and no fire is requested.
            verifyNoInteractions(agentTicketLock, applicationEventPublisher);
        }

        @ParameterizedTest
        @CsvSource({
                "RUNNING, DUTY_STOPPED",
                "QUEUED, DUTY_STOPPED",
                "RUNNING, DUTY_CHANGED",
                "QUEUED, DUTY_CHANGED"
        })
        @DisplayName("A running run and a fired queued run each hold one of the agent's slots, so their cancel requests "
                + "the agent's next fire, and no notice, because a cancel is no failure")
        void runHoldingASlot_isCancelledAndTheAgentsNextFireIsRequested(AgentRunState state, String reason) {
            // Arrange
            // The duty has one open run, which was fired a minute ago and so holds a slot.
            AgentRun dutyRun = aQueuedDutyRun();
            dutyRun.setState(state);
            dutyRun.setFiredAt(NOW.minus(Duration.ofMinutes(1)));
            when(agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyRun.getDutyId(),
                    AgentRunConstant.OPEN_STATES)).thenReturn(List.of(dutyRun));
            // The run is still open when the cancel ends it.
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, reason, 1);

            // Act: the open runs of the duty are cancelled.
            service.cancelOpenRunsOfDuty(organizationId, dutyRun.getDutyId(), reason);

            // Assert: the freed slot is offered to the agent's next run, and nobody is told of a failure.
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
            verify(applicationEventPublisher, never()).publishEvent(any(AgentDutyRunFailedEvent.class));
        }

        @Test
        @DisplayName("A queued run that was never fired holds no slot, so it ends cancelled and no fire is requested")
        void unfiredQueuedRun_isCancelledWithoutRequestingAFire() {
            // Arrange
            // The duty has one queued run that was never fired.
            AgentRun dutyRun = aQueuedDutyRun();
            when(agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyRun.getDutyId(),
                    AgentRunConstant.OPEN_STATES)).thenReturn(List.of(dutyRun));
            // The run is still open when the cancel ends it.
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_DUTY_STOPPED, 1);

            // Act: the open runs of the stopped duty are cancelled.
            service.cancelOpenRunsOfDuty(organizationId, dutyRun.getDutyId(), AgentRunConstant.REASON_DUTY_STOPPED);

            // Assert
            // The run ends cancelled because its duty stopped.
            verify(agentRunRepository).end(dutyRun.getId(), AgentRunState.CANCELLED,
                    AgentRunConstant.REASON_DUTY_STOPPED, null, AgentRunConstant.OPEN_STATES, NOW);
            // No slot came free, so no fire is requested.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A run that ended after it was read keeps that end: the cancel does not fail, so the stop of the "
                + "duty is not rolled back, and no fire is requested")
        void runEndedMeanwhile_keepsItsEndWithoutAFailureOrAFire() {
            // Arrange
            // The duty has one run that is running when the open runs are read.
            AgentRun dutyRun = aQueuedDutyRun();
            dutyRun.setState(AgentRunState.RUNNING);
            when(agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyRun.getDutyId(),
                    AgentRunConstant.OPEN_STATES)).thenReturn(List.of(dutyRun));
            // The run has ended by the time the cancel tries to end it.
            endsNow(dutyRun.getId(), AgentRunState.CANCELLED, AgentRunConstant.REASON_DUTY_STOPPED, 0);

            // Act and assert: cancelling the open runs of the stopped duty does not fail.
            assertThatCode(() -> service.cancelOpenRunsOfDuty(organizationId, dutyRun.getDutyId(),
                    AgentRunConstant.REASON_DUTY_STOPPED)).doesNotThrowAnyException();

            // Assert: no fire is requested for a run this cancel did not end.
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

        private AgentPlanVersionView planOnLockedTicket(PlanReviewState state, int versionNumber, AgentTicketView ticket) {
            AgentPlanVersionView plan = version(planId, state, versionNumber);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentPlanReader.find(planId)).thenReturn(Optional.of(plan));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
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

        /**
         * An approval of the ticket's newest plan version, with no open run, no BUILD run on the plan yet and no other
         * ticket building on its files, queues a BUILD run on that plan with the agent's firing owner and no ticket to
         * wait for, requests a fire for the agent, and the agent's card shows the ticket as BUILD_QUEUED.
         */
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
            verify(agentRunTicketReporter).reportPhase(organizationId, ticketId, agentId,
                    AgentWorkPhase.BUILD_QUEUED);
        }

        // Two builds on the same files would leave the conflict to a person at review.
        /**
         * An approval whose plan names a file that another ticket, KZN-3, builds on queues a BUILD run that waits for
         * that ticket and comments on the ticket that the build waits for KZN-3 because of the shared files. No fire is
         * requested.
         */
        @Test
        void queueAfterDecision_anotherTicketBuildsOnTheSameFiles_queuesAWaitingBuildAndSaysWhy() {
            decidedPlan(PlanReviewState.APPROVED, 1, 1);
            openRun(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
            ownerFiresAndRunIsStored();
            when(fileScopeOverlap.findOverlap(any(AgentPlanVersion.class)))
                    .thenReturn(Optional.of(new FileScopeOverlapInternal(otherTicketId, List.of(SHARED_PATH))));
            when(agentTicketReader.findLive(organizationId, otherTicketId)).thenReturn(Optional.of(
                    new AgentTicketView(otherTicketId, "KZN-3", TITLE, null, AgentTicketStage.IN_PROGRESS, false,
                            UUID.randomUUID(), organizationId, false)));

            service.queueAfterDecision(organizationId, ticketId, planId);

            assertThat(queuedRun().getWaitingForTicketId()).isEqualTo(otherTicketId);
            verify(agentRunTicketReporter).comment(organizationId, agentId, ticketId,
                    "Build waits for KZN-3: shared files backend/src/");
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        /**
         * An approval whose plan shares a file with another ticket's build tells the agent's owner, through the ticket
         * reporter and for this ticket, that the build waits, with the link to this ticket's runs in Skills. The whole
         * organization reads that notice, so it names neither the shared files nor the other ticket's key; the
         * ticket comment keeps both.
         */
        @Test
        @DisplayName("An approved plan that shares files with another ticket's build tells the owner the build waits, "
                + "with the link to the ticket's runs and without the files or the other ticket")
        void anotherTicketBuildsOnTheSameFiles_tellsTheOwnerTheBuildWaitsWithoutTheFilesOrTheOtherTicket() {
            // Arrange
            // The approved newest version of a ticket on its own board.
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            AgentPlanVersionView plan = planOnLockedTicket(PlanReviewState.APPROVED, 1, ticket);
            when(agentPlanReader.findLatest(ticketId)).thenReturn(Optional.of(plan));
            // This ticket's runs page in Skills, on this ticket's board.
            String runsUrl = "https://skills.example.com/runs/boards/board/tickets/ticket";
            when(agentRunTicketReporter.ticketRunsUrl(ticket.boardId(), ticketId)).thenReturn(runsUrl);
            // No open run and no build yet on the ticket, and an agent that fires.
            openRun(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
            ownerFiresAndRunIsStored();
            // The plan's files overlap the build of KZN-3, another ticket.
            when(fileScopeOverlap.findOverlap(any(AgentPlanVersion.class)))
                    .thenReturn(Optional.of(new FileScopeOverlapInternal(otherTicketId, List.of(SHARED_PATH))));
            when(agentTicketReader.findLive(organizationId, otherTicketId)).thenReturn(Optional.of(
                    new AgentTicketView(otherTicketId, "KZN-3", TITLE, null, AgentTicketStage.IN_PROGRESS, false,
                            UUID.randomUUID(), organizationId, false)));

            // Act: queue the work that follows the decision.
            service.queueAfterDecision(organizationId, ticketId, planId);

            // Assert: the owner is told only that the build waits, with the link to this ticket's runs.
            verify(agentRunTicketReporter).notifyOwner(organizationId, agentId, ticketId,
                    AgentWorkPhase.BUILD_WAITING, "The build waits for another ticket's build on the same files: "
                            + "see [the ticket's agent runs in the Agents app](" + runsUrl + ").");
        }

        /**
         * A request for changes on the newest version, with one rejected version and one plan run in the window, queues
         * a new PLAN run without a plan and requests a fire for the agent.
         */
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

        /**
         * A request for changes on version 3, the third rejected version, queues no run and reports the end on the
         * ticket with the rejected-too-often comment that names the version, the 3 rejections and the ticket's runs
         * URL, so a plan that keeps missing stops spending sessions. No fire is requested.
         */
        @Test
        void queueAfterDecision_thirdRejectedVersion_queuesNothingAndSendsTheTicketBackToTodoWithAComment() {
            decidedPlan(PlanReviewState.CHANGES_REQUESTED, 3, 3);
            openRun(false);
            noReplanYet(3L);
            String runsUrl = "https://skills.example.com/runs/boards/board/tickets/ticket";
            when(agentRunTicketReporter.ticketRunsUrl(any(UUID.class), eq(ticketId))).thenReturn(runsUrl);

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunTicketReporter).reportEnd(organizationId, agentId, ticketId,
                    String.format(AgentRunConstant.COMMENT_PLAN_REJECTED_TOO_OFTEN, 3, 3L, runsUrl));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher);
        }

        // The plan run that proposed the version may still run; its finish queues the decision.
        /**
         * A decision on a ticket that still has a QUEUED or RUNNING run queues nothing, checks no file overlap and
         * requests no fire.
         */
        @Test
        void queueAfterDecision_ticketHasAnOpenRun_queuesNothing() {
            decidedPlan(PlanReviewState.APPROVED, 1, 1);
            openRun(true);

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher, fileScopeOverlap);
        }

        /**
         * An approval of version 1 when version 2 is the ticket's newest queues nothing, checks no file overlap and
         * requests no fire, because only the decision on the newest version queues a run.
         */
        @Test
        void queueAfterDecision_newerVersionExists_queuesNothing() {
            decidedPlan(PlanReviewState.APPROVED, 1, 2);

            service.queueAfterDecision(organizationId, ticketId, planId);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher, fileScopeOverlap);
        }

        // A decision event delivered twice, or the sweep after the listener, must not build the plan twice.
        /**
         * An approval whose plan already has a BUILD run logs the already-queued skip and queues nothing: no firing
         * owner is looked up, no file overlap is checked, nothing is commented and no fire is requested.
         */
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

        /**
         * A request for changes after which a PLAN run was created already logs the already-queued skip and queues
         * nothing. The rejected versions are not counted, no firing owner is looked up, nothing is reported on the
         * ticket and no fire is requested.
         */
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
        /**
         * An approval on a DONE ticket logs the ticket-done skip and queues nothing, without reading the newest
         * version, looking up a firing owner, checking file overlap, commenting or requesting a fire.
         */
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

        /**
         * When the ticket row cannot be locked because the ticket is gone, the decision logs the ticket-done skip and
         * neither reads a plan, touches the runs nor requests a fire.
         */
        @Test
        void queueAfterDecision_ticketGone_queuesNothingAndReadsNoPlan() {
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(false);

            service.queueAfterDecision(organizationId, ticketId, planId);

            skipped(AgentRunServiceLogConstant.SKIP_TICKET_DONE);
            verifyNoInteractions(agentPlanReader, agentRunRepository, applicationEventPublisher);
        }

        // The ticket says why an approval built nothing, so the decision is not lost without a trace.
        /**
         * An approval of version 2 for an agent without a firing owner comments on the ticket that the approved version
         * 2 queued no run, stores no run and requests no fire.
         */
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

        private void planOnLockedTicket(PlanReviewState state, AgentTicketView ticket) {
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
            lenient().when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
        }

        private void newestWithoutBuildOrOpenRun() {
            when(agentPlanReader.findLatest(ticketId)).thenReturn(Optional.of(plan));
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(agentRunRepository.existsByPlanIdAndKind(planId, AgentRunKind.BUILD)).thenReturn(false);
        }

        /**
         * The sweep's call for an approved newest version without a BUILD run or an open run returns true: it locks the
         * ticket row, then reads the plan, then stores a BUILD run on that plan with the agent's firing owner, and
         * requests a fire for the agent.
         */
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
        /**
         * When the agent still has no firing owner, the sweep's call returns false, stores no run, logs the
         * not-fireable skip at debug and logs no warning, and neither comments on the ticket nor requests a fire.
         */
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

        /**
         * The sweep's call for an approved version on a DONE ticket returns false and logs the ticket-done skip at
         * debug, never at info, because the sweep repeats the call every few minutes. No run is stored, no firing owner
         * is looked up, nothing is reported and no fire is requested.
         */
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
        /**
         * The sweep's call for a version with changes requested returns false without touching the runs, the routine
         * service, the ticket reporter or the fire requests.
         */
        @Test
        void queueApprovedBuild_rejectedVersion_queuesNothing() {
            planOnLockedTicket(PlanReviewState.CHANGES_REQUESTED, ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId));

            boolean queued = service.queueApprovedBuild(organizationId, ticketId, planId);

            assertThat(queued).isFalse();
            verifyNoInteractions(agentRunRepository, agentRoutineService, agentRunTicketReporter,
                    applicationEventPublisher);
        }

        /**
         * When the ticket row cannot be locked because the ticket is gone, the sweep's call returns false without
         * reading a plan, touching the runs or requesting a fire.
         */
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

        private void skillsLists(String remoteUrl, RepositoryStatus status) {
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

        /**
         * A running plan run of the ticket's agent whose plan for korurlabs/sandbox, an ACTIVE repository on the
         * Skills list and in the GitHub installation, passes every check on an open ticket and is stored as the given
         * version of the ticket's plan, whose page is https://skills.example.com/plan.
         */
        private AgentRun aRunningPlanRunWhosePlanIsStoredAsVersion(int versionNumber) {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("korurlabs/sandbox");
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            PlanVersion planVersion = PlanVersion.builder().id(UUID.randomUUID()).planId(UUID.randomUUID())
                    .number(versionNumber).content(CONTENT).build();
            when(planService.submitAgentVersion(organizationId, ticketId, agentId, repositoryId, TITLE, CONTENT))
                    .thenReturn(planVersion);
            when(planQueryService.getPlanPageUrl(planVersion.getPlanId())).thenReturn("https://skills.example.com/plan");
            when(agentPlanVersionRepository.saveAndFlush(any(AgentPlanVersion.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));
            return run;
        }

        /**
         * The first plan a run submits tells the people who may decide it, through the ticket reporter and for this
         * ticket, the same waiting text the ticket comment carries, with version 1 and the plan's page link. The
         * run's stored plans are read before the new one is stored, so the new plan never counts as an earlier one.
         */
        @Test
        @DisplayName("A run's first plan tells the people who may decide it that the plan waits for approval")
        void firstPlanOfTheRun_tellsTheDecidersThePlanWaits() {
            // Arrange
            // A running plan run of the ticket's agent submits a plan that is stored as version 1.
            AgentRun run = aRunningPlanRunWhosePlanIsStoredAsVersion(1);
            // The run has stored no plan before.
            when(agentPlanVersionRepository.existsByRunId(run.getId())).thenReturn(false);

            // Act: the agent submits its plan.
            service.submitPlan(agent(), run.getId(), new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT,
                    FILE_SCOPE));

            // Assert
            // The deciders are told version 1 waits, with the plan's page link.
            verify(agentRunTicketReporter).notifyDeciders(organizationId, agentId, ticketId,
                    "Plan v1 is waiting for approval: [review the plan in the Agents app](https://skills.example.com/plan)");
            // The run's stored plans were read before the new plan was stored.
            InOrder planStoreOrder = inOrder(agentPlanVersionRepository);
            planStoreOrder.verify(agentPlanVersionRepository).existsByRunId(run.getId());
            planStoreOrder.verify(agentPlanVersionRepository).saveAndFlush(any(AgentPlanVersion.class));
        }

        /**
         * A run that already stored a plan and submits another, here version 2, still writes the waiting text on the
         * ticket in the agent's name, but sends the deciders no notice: the new version replaces the one on the plan
         * page they already got a link to, and a session that submits in a loop must not flood them.
         */
        @Test
        @DisplayName("A later plan of the same run is noted on the ticket but sends the deciders no new notice")
        void laterPlanOfTheSameRun_commentsOnTheTicketButTellsNoDecider() {
            // Arrange
            // A running plan run of the ticket's agent submits a plan that is stored as version 2.
            AgentRun run = aRunningPlanRunWhosePlanIsStoredAsVersion(2);
            // The run stored a plan before.
            when(agentPlanVersionRepository.existsByRunId(run.getId())).thenReturn(true);

            // Act: the agent submits a plan again.
            service.submitPlan(agent(), run.getId(), new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT,
                    FILE_SCOPE));

            // Assert
            // The ticket says, in the agent's name, that version 2 waits, with the plan's page link.
            verify(agentRunTicketReporter).comment(organizationId, agentId, ticketId,
                    "Plan v2 is waiting for approval: [review the plan in the Agents app](https://skills.example.com/plan)");
            // No decider is sent a notice.
            verify(agentRunTicketReporter, never()).notifyDeciders(any(), any(), any(), any());
        }

        // GitHub names are case-insensitive, so the plan's spelling finds the listed repository and the
        // installation's repository, and the plan is stored under the Skills repository with the name as the
        // installation spells it, the name its pull requests carry.
        /**
         * A RUNNING plan run that submits a plan for KorurLabs/Sandbox, an ACTIVE repository of the Skills list that the
         * GitHub installation lists too, creates the plan version under that Skills repository and stores the agent plan
         * version with the repository name KorurLabs/Sandbox and the id of the created plan version.
         */
        @Test
        void submitPlan_activeSkillsRepositoryInTheGithubInstallation_storesThePlanUnderTheInstallationName() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("KorurLabs/Other", "KorurLabs/Sandbox");
            AgentTicketView ticket = ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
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

        // An agent's own machine token can add a repository to the Skills list, so the list alone is not enough:
        // only an organization Owner chooses the installation's repositories.
        /**
         * A plan for a repository that is ACTIVE on the Skills list but not listed by the GitHub installation is refused
         * with a NotFoundException of code SKL_AGW_041 that names the repository. No plan version is created or stored
         * and no ticket row is locked.
         */
        @Test
        void submitPlan_activeSkillsRepositoryNotInTheGithubInstallation_throwsNotFoundAndStoresNoPlan() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("korurlabs/other");

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_041");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_REPOSITORY, "korurlabs/sandbox");
                    });
            verifyNoInteractions(planService, agentPlanVersionRepository, agentTicketLock);
        }

        /**
         * When GitHub is not connected for the run's organization, a plan for a listed repository is refused with a
         * NotFoundException of code SKL_AGW_040 without asking GitHub for its repositories. No plan version is created
         * or stored and no ticket row is locked.
         */
        @Test
        void submitPlan_githubNotConnectedForTheOrganization_throwsNotFoundAndStoresNoPlan() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_040"));
            verify(githubClient, never()).listRepositories();
            verifyNoInteractions(planService, agentPlanVersionRepository, agentTicketLock);
        }

        // An archived repository is closed to agents as it is to recording.
        /**
         * A plan for a repository that is ARCHIVED on the Skills list is refused with a ValidationException of code
         * SKL_AGW_009 before GitHub is asked. No plan version is created or stored.
         */
        @Test
        void submitPlan_archivedRepository_isRefusedAndStoresNoPlan() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ARCHIVED);

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_009"));
            verifyNoInteractions(planService, agentPlanVersionRepository, githubClient);
        }

        // A repository on another host with the same owner and name is not the GitHub repository the plan names.
        /**
         * A plan for korurlabs/sandbox when the Skills list holds that owner and name only on gitlab.com is refused with
         * a ValidationException of code SKL_AGW_009 that names the repository. No plan version is created or stored.
         */
        @Test
        void submitPlan_repositoryNotOnTheSkillsListAsGithubRepository_isRefusedAndStoresNoPlan() {
            AgentRun run = runningPlan();
            skillsLists("gitlab.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_009");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_REPOSITORY, "korurlabs/sandbox");
                    });
            verifyNoInteractions(planService, agentPlanVersionRepository);
        }

        /**
         * A plan with an empty file scope on a DRILL ticket is accepted: the plan version is created and the agent
         * plan version is stored with an empty scope, so its build neither waits nor holds another back.
         */
        @Test
        void submitPlan_emptyScopeOnDrillTicket_storesThePlanWithAnEmptyScope() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("korurlabs/sandbox");
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(drillTicket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            when(agentPlanReader.findLatest(ticketId)).thenReturn(Optional.empty());
            PlanVersion planVersion = PlanVersion.builder().id(UUID.randomUUID()).planId(UUID.randomUUID())
                    .number(1).content(CONTENT).build();
            when(planService.submitAgentVersion(organizationId, ticketId, agentId, repositoryId, TITLE, CONTENT))
                    .thenReturn(planVersion);
            when(agentPlanVersionRepository.saveAndFlush(any(AgentPlanVersion.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            service.submitPlan(agent(), run.getId(), new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT,
                    List.of()));

            ArgumentCaptor<AgentPlanVersion> stored = ArgumentCaptor.forClass(AgentPlanVersion.class);
            verify(agentPlanVersionRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getFileScope()).isEmpty();
        }

        // An empty scope shares no file with any build, so a code plan without one would skip the conflict check.
        /**
         * A plan with an empty file scope on a ticket that is not a drill is refused with a ValidationException of
         * code SKL_AGW_043 that names the run. No plan version is created or stored.
         */
        @Test
        void submitPlan_emptyScopeOnOtherTicket_throwsValidationAndStoresNoPlan() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("korurlabs/sandbox");
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));

            assertThatThrownBy(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, List.of())))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_043");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_RUN_ID, run.getId().toString());
                    });
            verifyNoInteractions(planService, agentPlanVersionRepository);
        }

        /** A running plan run whose plan for korurlabs/sandbox passes every check up to the ticket row. */
        private AgentRun aRunningPlanRunThatReachesTheTicketRow() {
            AgentRun run = runningPlan();
            skillsLists("github.com/korurlabs/sandbox", RepositoryStatus.ACTIVE);
            githubInstallationLists("korurlabs/sandbox");
            when(agentTicketLock.lock(organizationId, ticketId)).thenReturn(true);
            return run;
        }

        /** The same run on a ticket that is still live, whose work the given duty started. */
        private AgentRun aRunningPlanRunOfATicketStartedBy(UUID startingDutyId) {
            AgentRun run = aRunningPlanRunThatReachesTheTicketRow();
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.RUNNING));
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_PROGRESS, organizationId, agentId)));
            when(agentRunRepository.findStartingDutyId(organizationId, ticketId))
                    .thenReturn(Optional.of(startingDutyId));
            return run;
        }

        /** A duty of the organization that works in the given repository. */
        private Duty aDutyThatWorksIn(UUID dutyRepositoryId) {
            return Duty.builder().id(UUID.randomUUID()).organizationId(organizationId).repositoryId(dutyRepositoryId)
                    .build();
        }

        @Test
        @DisplayName("A plan for the repository of the duty that started the ticket is stored")
        void repositoryOfTheStartingDuty_storesThePlan() {
            // Arrange
            // A running plan run submits a plan that passes every other check.
            AgentRun run = aRunningPlanRunWhosePlanIsStoredAsVersion(1);
            // The duty that started the ticket works in the repository the plan names.
            Duty startingDuty = aDutyThatWorksIn(repositoryId);
            when(agentRunRepository.findStartingDutyId(organizationId, ticketId))
                    .thenReturn(Optional.of(startingDuty.getId()));
            when(dutyQueryService.findDuty(organizationId, startingDuty.getId()))
                    .thenReturn(Optional.of(startingDuty));

            // Act: the agent submits its plan.
            service.submitPlan(agent(), run.getId(), new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT,
                    FILE_SCOPE));

            // Assert: the plan is stored.
            verify(agentPlanVersionRepository).saveAndFlush(any(AgentPlanVersion.class));
            // The duty was found only once the ticket row was held.
            InOrder checkOrder = inOrder(agentTicketLock, agentRunRepository, dutyQueryService);
            checkOrder.verify(agentTicketLock).lock(organizationId, ticketId);
            checkOrder.verify(agentRunRepository).findStartingDutyId(organizationId, ticketId);
            checkOrder.verify(dutyQueryService).findDuty(organizationId, startingDuty.getId());
            // The duty row is never locked: the ticket row is already held, and a duty is locked before a ticket.
            verify(dutyQueryService, never()).lockDuty(any(), any());
        }

        @Test
        @DisplayName("A plan for another repository than the one of the duty that started the ticket is refused")
        void repositoryOtherThanTheStartingDutys_isRefusedAndStoresNoPlan() {
            // Arrange
            // The duty that started the ticket works in another repository than the plan names.
            Duty startingDuty = aDutyThatWorksIn(UUID.randomUUID());
            AgentRun run = aRunningPlanRunOfATicketStartedBy(startingDuty.getId());
            when(dutyQueryService.findDuty(organizationId, startingDuty.getId()))
                    .thenReturn(Optional.of(startingDuty));

            // Act: the agent submits its plan.
            Throwable refusal = catchThrowable(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)));

            // Assert: the plan is refused, and no plan is stored.
            assertRefusedForTheStartingDuty(refusal);
        }

        @Test
        @DisplayName("A plan is refused when the duty that started the ticket is gone")
        void startingDutyGone_isRefusedAndStoresNoPlan() {
            // Arrange
            // The duty that started the ticket no longer exists, so its repository is unknown.
            UUID goneDutyId = UUID.randomUUID();
            AgentRun run = aRunningPlanRunOfATicketStartedBy(goneDutyId);
            when(dutyQueryService.findDuty(organizationId, goneDutyId)).thenReturn(Optional.empty());

            // Act: the agent submits its plan.
            Throwable refusal = catchThrowable(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)));

            // Assert: the plan is refused, and no plan is stored.
            assertRefusedForTheStartingDuty(refusal);
        }

        /** The refusal carries SKL_AGW_055 and left no plan behind. */
        private void assertRefusedForTheStartingDuty(Throwable refusal) {
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_055"));
            verifyNoInteractions(planService, agentPlanVersionRepository);
        }

        @Test
        @DisplayName("A plan of a ticket no duty started is stored without reading a duty")
        void ticketNoDutyStarted_storesThePlanAndReadsNoDuty() {
            // Arrange
            // A running plan run submits a plan that passes every other check.
            AgentRun run = aRunningPlanRunWhosePlanIsStoredAsVersion(1);
            // No run of the ticket names a duty.
            when(agentRunRepository.findStartingDutyId(organizationId, ticketId)).thenReturn(Optional.empty());

            // Act: the agent submits its plan.
            service.submitPlan(agent(), run.getId(), new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT,
                    FILE_SCOPE));

            // Assert: the plan is stored and no duty was read.
            verify(agentPlanVersionRepository).saveAndFlush(any(AgentPlanVersion.class));
            verifyNoInteractions(dutyQueryService);
        }

        @Test
        @DisplayName("A run that ended before the ticket row was held is refused as not running, and no duty is read")
        void runEndedMeanwhile_isRefusedAsNotRunningAndReadsNoDuty() {
            // Arrange
            // The run was running when the agent submitted, and a person cancelled it before the ticket row was held.
            AgentRun run = aRunningPlanRunThatReachesTheTicketRow();
            when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.CANCELLED));

            // Act: the agent submits its plan.
            Throwable refusal = catchThrowable(() -> service.submitPlan(agent(), run.getId(),
                    new AgentPlanSubmitRequest("korurlabs/sandbox", CONTENT, FILE_SCOPE)));

            // Assert: the run is refused as not running.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_019"));
            // The starting duty was neither looked up nor read, and no plan is stored.
            verify(agentRunRepository, never()).findStartingDutyId(any(), any());
            verifyNoInteractions(dutyQueryService, planService, agentPlanVersionRepository);
        }
    }

    @Nested
    class AllowPush {

        /**
         * An answer that allows the push onto the agent's own open pull request stamps the allowance time (the
         * clock's now) on that pull request of the agent's organization, repository and branch, and the answer
         * is returned unchanged.
         */
        @Test
        void ownPullRequestAnswer_stampsTheAllowanceOnThePullRequest() {
            User caller = agent();
            AgentPushAllowanceQueryRequest request = pushQuery();
            AgentPushAllowanceResponse answer =
                    new AgentPushAllowanceResponse(true, 2, 10, AgentPushAllowanceReason.OWN_PULL_REQUEST);
            when(agentRunQueryService.findPushAllowance(caller, request)).thenReturn(answer);

            AgentPushAllowanceResponse result = service.allowPush(caller, request);

            assertThat(result).isSameAs(answer);
            verify(agentPullRequestRepository).recordPushAllowance(organizationId, "korurlabs/sandbox",
                    "claude/OPS-12", AgentPullRequestState.OPEN, NOW);
        }

        /**
         * Every answer other than OWN_PULL_REQUEST (an allowed own run, or any refusal) stamps nothing, because
         * only a push onto an open agent pull request has an allowance to count against its head moves.
         */
        @Test
        void anyOtherAnswer_stampsNothing() {
            User caller = agent();
            AgentPushAllowanceQueryRequest request = pushQuery();
            for (AgentPushAllowanceReason reason : AgentPushAllowanceReason.values()) {
                if (reason == AgentPushAllowanceReason.OWN_PULL_REQUEST) {
                    continue;
                }
                AgentPushAllowanceResponse answer =
                        new AgentPushAllowanceResponse(reason == AgentPushAllowanceReason.OWN_RUN, 0, 10, reason);
                when(agentRunQueryService.findPushAllowance(caller, request)).thenReturn(answer);

                AgentPushAllowanceResponse result = service.allowPush(caller, request);

                assertThat(result).isSameAs(answer);
            }
            verify(agentPullRequestRepository, never()).recordPushAllowance(any(), any(), any(), any(), any());
        }

        /** The query of a push by session-1 to claude/OPS-12 of korurlabs/sandbox. */
        private AgentPushAllowanceQueryRequest pushQuery() {
            AgentPushAllowanceQueryRequest request = new AgentPushAllowanceQueryRequest();
            request.setRepository("korurlabs/sandbox");
            request.setBranch("claude/OPS-12");
            request.setSessionId("session-1");
            return request;
        }
    }

    @Nested
    class StartPlan {

        private AgentTicketView lockedTicket(AgentTicketStage status, UUID... assigneeIds) {
            AgentTicketView ticket = ticket(status, organizationId, assigneeIds);
            when(agentTicketLock.lock(any(), eq(ticketId))).thenReturn(true);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket));
            return ticket;
        }

        private void ownerFires() {
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.of(ownerId));
        }

        /**
         * A person who is neither an ADMIN nor the owner of the agent gets the access check's ForbiddenException when
         * starting a plan run. No firing owner is looked up, no run is stored and no fire is requested.
         */
        @Test
        void startPlan_neitherAdminNorOwnerOfTheAgent_throwsForbiddenAndQueuesNothing() {
            User person = person();
            AgentTicketView ticket = lockedTicket(AgentTicketStage.TODO, agentId);
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));

            assertThatThrownBy(() -> service.startPlan(person, organizationId, ticket.boardId(), ticketId, agentId))
                    .isSameAs(refused);
            verify(agentRunRepository, never()).saveAndFlush(any());
            verifyNoInteractions(agentRoutineService, applicationEventPublisher);
        }

        /**
         * A person's start for an agent assigned to a TODO ticket without an approved plan, an open run or plan runs in
         * the window passes the agent guard and the ADMIN or agent owner check, stores a PLAN run with the agent's
         * firing owner and requests a fire for the agent.
         */
        @Test
        void startPlan_assignedAgentOnTodoTicket_queuesAPlanRunAndAsksForAFire() {
            User person = person();
            AgentTicketView ticket = lockedTicket(AgentTicketStage.TODO, agentId);
            ownerFires();
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(false);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)).thenReturn(false);
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(eq(ticketId), eq(AgentRunKind.PLAN),
                    any(Instant.class))).thenReturn(0L);
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            service.startPlan(person, organizationId, ticket.boardId(), ticketId, agentId);

            ArgumentCaptor<AgentRun> stored = ArgumentCaptor.forClass(AgentRun.class);
            verify(agentRunRepository).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getKind()).isEqualTo(AgentRunKind.PLAN);
            assertThat(stored.getValue().getAgentOwnerUserId()).isEqualTo(ownerId);
            verify(agentValidator).ensureCallerIsNotAgent(person, AgentConstant.ACTION_AGENT_RUN_CONTROL);
            verify(userAccessHelper).requireAdminOrAgentOwner(person, organizationId, List.of(agentId));
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
        }

        /**
         * A start of a plan run on a ticket IN_REVIEW is refused with a ConflictException of code SKL_AGW_031 and no
         * run is stored.
         */
        @Test
        void startPlan_ticketNotInTodo_answersConflictAndQueuesNothing() {
            AgentTicketView ticket = lockedTicket(AgentTicketStage.IN_REVIEW, agentId);
            ownerFires();

            assertThatThrownBy(() -> service.startPlan(person(), organizationId, ticket.boardId(), ticketId,
                    agentId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_031"));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        /**
         * A start of a plan run on a TODO ticket that already has an approved plan is refused with a ConflictException
         * of code SKL_AGW_032 and no run is stored, because an approved plan is built, not planned again.
         */
        @Test
        void startPlan_ticketHasAnApprovedPlan_answersConflictAndQueuesNothing() {
            AgentTicketView ticket = lockedTicket(AgentTicketStage.TODO, agentId);
            ownerFires();
            when(agentPlanReader.hasApproved(ticketId)).thenReturn(true);

            assertThatThrownBy(() -> service.startPlan(person(), organizationId, ticket.boardId(), ticketId,
                    agentId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_032"));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        /**
         * A start of a plan run for a user who is not an assigned agent of the ticket is refused with a
         * ValidationException of code SKL_AGW_011. No firing owner is looked up and no run is stored.
         */
        @Test
        void startPlan_userIsNotAnAssignedAgent_answersUnprocessableAndQueuesNothing() {
            AgentTicketView ticket = lockedTicket(AgentTicketStage.TODO);

            assertThatThrownBy(() -> service.startPlan(person(), organizationId, ticket.boardId(), ticketId,
                    agentId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_011"));
            verifyNoInteractions(agentRoutineService);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        /**
         * A start of a plan run called by an agent rethrows the agent guard's ForbiddenException before any ticket
         * lock, run read or fire request.
         */
        @Test
        void startPlan_agentCaller_isRefusedBeforeAnyRead() {
            User caller = agent();
            ForbiddenException refused = refusedAsAgent(caller);

            assertThatThrownBy(() -> service.startPlan(caller, organizationId, UUID.randomUUID(), ticketId, agentId))
                    .isSameAs(refused);
            verifyNoInteractions(agentTicketLock, agentRunRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Starting work on a ticket from a duty run")
    class StartTicketByDutyRun {

        private static final Instant A_WEEK_AGO = Instant.parse("2026-11-23T10:00:00Z");

        private final User callingAgent = agent();
        private final AgentRun dutyRun = aRunningDutyRun();
        private final UUID dutyId = dutyRun.getDutyId();

        /** A duty run of the agent that has been running for an hour. */
        private AgentRun aRunningDutyRun() {
            AgentRun runningDutyRun = aQueuedDutyRun();
            runningDutyRun.setState(AgentRunState.RUNNING);
            runningDutyRun.setStartedAt(NOW.minus(Duration.ofHours(1)));
            return runningDutyRun;
        }

        /**
         * Everything allows the start: the duty may start one ticket a week and started none, and the agent, which can
         * be fired, made the TODO ticket during the run. Each test then changes the one fact it is about, so a refusal
         * leaves the later stubs unused.
         */
        private void aTicketTheDutyRunMayStart(String dutyName) {
            Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).agentUserId(agentId)
                    .status(DutyStatus.ACTIVE).name(dutyName).maxTicketStartsPerWeek(1).build();
            AgentTicketOrigin madeDuringTheRun = new AgentTicketOrigin(agentId, NOW.minus(Duration.ofMinutes(10)),
                    false, false);
            lenient().when(agentRunQueryService.lockRunningDutyRun(callingAgent, dutyRun.getId())).thenReturn(dutyRun);
            lenient().when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.of(duty));
            lenient().when(agentTicketLock.lock(organizationId, ticketId)).thenReturn(true);
            lenient().when(agentTicketReader.findOrigin(organizationId, ticketId))
                    .thenReturn(Optional.of(madeDuringTheRun));
            lenient().when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.TODO, organizationId)));
            lenient().when(agentRoutineService.findFiringOwner(organizationId, agentId))
                    .thenReturn(Optional.of(ownerId));
            lenient().when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));
        }

        @Test
        @DisplayName("A ticket the duty run may start gets the agent, a plan run that names the duty, and a comment")
        void startableTicket_queuesAPlanRunThatNamesTheDuty() {
            // Arrange: the agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");

            // Act: the duty run starts work on the ticket.
            AgentRun planRun = service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId);

            // Assert
            // The plan run belongs to the ticket and the agent, is paid by the agent's owner and names the duty.
            assertThat(planRun.getKind()).isEqualTo(AgentRunKind.PLAN);
            assertThat(planRun.getState()).isEqualTo(AgentRunState.QUEUED);
            assertThat(planRun.getOrganizationId()).isEqualTo(organizationId);
            assertThat(planRun.getTicketId()).isEqualTo(ticketId);
            assertThat(planRun.getAgentUserId()).isEqualTo(agentId);
            assertThat(planRun.getAgentOwnerUserId()).isEqualTo(ownerId);
            assertThat(planRun.getStartedByDutyId()).isEqualTo(dutyId);
            // It works on a ticket, so it is not itself a run of the duty.
            assertThat(planRun.getDutyId()).isNull();
            // That run is stored, the agent is on the ticket and a fire is asked for.
            verify(agentRunRepository).saveAndFlush(planRun);
            verify(agentTicketAssigner).assignForDutyStart(organizationId, ticketId, agentId);
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(organizationId, agentId));
            // The people on the ticket read which duty started the work.
            verify(agentRunTicketReporter).comment(organizationId, agentId, ticketId,
                    "Duty `Weekly check` started work on this ticket.");
        }

        @Test
        @DisplayName("The starts of the week are counted while the duty is locked, and before the ticket is locked")
        void weeklyStarts_areCountedAfterTheDutyIsLocked() {
            // Arrange: the agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");

            // Act: the duty run starts work on the ticket.
            service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId);

            // Assert: the duty is locked first, then its last seven days are counted, then the ticket is locked, and
            // only then the agent is put on the ticket.
            InOrder steps = inOrder(agentRunQueryService, agentRunRepository, agentTicketLock, agentTicketAssigner);
            steps.verify(agentRunQueryService).lockRunningDutyRun(callingAgent, dutyRun.getId());
            steps.verify(agentRunRepository).countStartedByDutySince(organizationId, dutyId, A_WEEK_AGO);
            steps.verify(agentTicketLock).lock(organizationId, ticketId);
            steps.verify(agentTicketAssigner).assignForDutyStart(organizationId, ticketId, agentId);
        }

        @Test
        @DisplayName("A duty run that may not start a ticket is refused before any ticket is read")
        void refusedDutyRun_readsNoTicket() {
            // Arrange: the duty run has already ended.
            ConflictException refused = new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_RUNNING);
            when(agentRunQueryService.lockRunningDutyRun(callingAgent, dutyRun.getId())).thenThrow(refused);

            // Act: the ended duty run asks for a start.
            Throwable refusal = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the caller gets that refusal, and no ticket was locked, read or changed.
            assertThat(refusal).isSameAs(refused);
            verifyNoInteractions(agentTicketLock, agentTicketReader, agentTicketAssigner);
        }

        @Test
        @DisplayName("A ticket that is not in TODO is refused and stays as it is")
        void ticketOutsideTodo_isRefused() {
            // Arrange
            // The agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");
            // The ticket is already in review.
            when(agentTicketReader.findLive(organizationId, ticketId))
                    .thenReturn(Optional.of(ticket(AgentTicketStage.IN_REVIEW, organizationId)));

            // Act: the duty run asks to start the ticket.
            Throwable refusal = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the refusal names the stage as the reason, and nobody is assigned and nothing is queued.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_011"));
            verifyNoInteractions(agentTicketAssigner, applicationEventPublisher, agentRunTicketReporter);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        @DisplayName("An agent that cannot be fired is not put on the ticket")
        void agentThatCannotBeStarted_isRefused() {
            // Arrange
            // The agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");
            // The agent has no owner it can be fired for.
            when(agentRoutineService.findFiringOwner(organizationId, agentId)).thenReturn(Optional.empty());

            // Act: the duty run asks to start the ticket.
            Throwable refusal = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the start is refused, and nobody is assigned and nothing is queued.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_011"));
            verifyNoInteractions(agentTicketAssigner, applicationEventPublisher, agentRunTicketReporter);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        @DisplayName("A ticket that used its plan runs of the day is refused")
        void planRunLimitReached_isRefused() {
            // Arrange
            // The agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");
            // A ticket may have no plan run at all, so even a new ticket is at the limit.
            agentRunProperties.setMaxPlanRunsPerTicket(0);

            // Act: the duty run asks to start the ticket.
            Throwable refusal = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the start is refused, and nobody is assigned and nothing is queued.
            assertThat(refusal).isInstanceOf(TooManyRequestsException.class);
            verifyNoInteractions(agentTicketAssigner, applicationEventPublisher, agentRunTicketReporter);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        @DisplayName("When the ticket app refuses the agent as assignee, no run is queued")
        void refusedAssignee_queuesNothing() {
            // Arrange
            // The agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");
            // The agent's role on the board is too low to be assigned.
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(agentTicketAssigner).assignForDutyStart(organizationId, ticketId, agentId);

            // Act: the duty run asks to start the ticket.
            Throwable refusal = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the caller gets that refusal, and no run, fire or comment follows.
            assertThat(refusal).isSameAs(refused);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher, agentRunTicketReporter);
        }

        @Test
        @DisplayName("A run queued in parallel on the ticket refuses the start, so the whole start is rolled back")
        void runNotStored_reachesTheCaller() {
            // Arrange
            // The agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");
            // Another run of the ticket was stored in the meantime, and the database allows one open run a ticket.
            when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                    .thenThrow(violationOf(AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT));

            // Act: the duty run asks to start the ticket.
            Throwable refusal = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the caller hears that the ticket has an open run, and no fire or comment follows.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_016"));
            verifyNoInteractions(applicationEventPublisher, agentRunTicketReporter);
        }

        @Test
        @DisplayName("A comment that cannot be written fails the start, so the whole start is rolled back")
        void commentNotWritten_reachesTheCaller() {
            // Arrange
            // The agent made a new ticket during its duty run.
            aTicketTheDutyRunMayStart("Weekly check");
            // The ticket app fails to write the comment.
            IllegalStateException failure = new IllegalStateException("comment not written");
            doThrow(failure).when(agentRunTicketReporter).comment(eq(organizationId), eq(agentId), eq(ticketId),
                    anyString());

            // Act: the duty run asks to start the ticket.
            Throwable thrown = catchThrowable(
                    () -> service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId));

            // Assert: the failure is not swallowed.
            assertThat(thrown).isSameAs(failure);
        }

        // Duty names a person could type to break out of the code span, with the name as the comment shows it.
        private static List<Arguments> dutyNamesWithMarkup() {
            return List.of(
                    Arguments.of("backtick", "Check `all` now", "Check 'all' now"),
                    Arguments.of("line feed", "Check\n# Heading", "Check # Heading"),
                    Arguments.of("carriage return", "Check\r# Heading", "Check # Heading"),
                    Arguments.of("tab", "Check\tall", "Check all"),
                    Arguments.of("link", "[Check](https://example.com)", "[Check](https://example.com)"),
                    Arguments.of("link after a backtick", "`[Check](https://example.com)",
                            "'[Check](https://example.com)"),
                    Arguments.of("mention after a backtick", "` @ada", "' @ada"),
                    Arguments.of("percent sign", "Check 100%s of %d", "Check 100%s of %d"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("dutyNamesWithMarkup")
        @DisplayName("Markup in the duty's name stays inside the code span of the comment, shown as plain text")
        void dutyNameWithMarkup_isWrittenAsCode(String markup, String dutyName, String nameInComment) {
            // Arrange: the duty that starts the ticket has a name with markup in it.
            aTicketTheDutyRunMayStart(dutyName);

            // Act: the duty run starts work on the ticket.
            service.startTicketByDutyRun(callingAgent, dutyRun.getId(), ticketId);

            // Assert: the comment holds the name in one code span that nothing in the name can end.
            verify(agentRunTicketReporter).comment(organizationId, agentId, ticketId,
                    "Duty `" + nameInComment + "` started work on this ticket.");
        }
    }

    // Kazan never fires a waiting run, so only a session that read its id elsewhere can ask to start it.
    /**
     * A start of a QUEUED BUILD run that waits for another ticket is refused with a ConflictException of code
     * SKL_AGW_034 before the agent's fire lock or the ticket row is taken.
     */
    @Test
    void start_runWaitsForAnotherTicket_answersConflictAndTakesNoLock() {
        AgentRun waiting = run(AgentRunKind.BUILD, AgentRunState.QUEUED);
        waiting.setWaitingForTicketId(UUID.randomUUID());
        when(agentRunRepository.findByIdAndOrganizationId(waiting.getId(), organizationId))
                .thenReturn(Optional.of(waiting));

        assertThatThrownBy(() -> service.start(agent(), waiting.getId(), SESSION_ID, SESSION_URL, null))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_034"));
        verify(agentRunRepository, never()).lockFires(anyString());
        verifyNoInteractions(agentTicketLock);
    }
}
