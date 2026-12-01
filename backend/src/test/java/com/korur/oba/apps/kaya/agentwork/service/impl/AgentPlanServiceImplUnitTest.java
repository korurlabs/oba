package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanDecisionRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlan;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanDecision;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentPlanDecidedEvent;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentPlanServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String TICKET_KEY = "KZN-7";
    private static final String ALLOWED_REPOSITORY = "korurlabs/Sandbox";
    private static final String REQUESTED_REPOSITORY = "korurlabs/sandbox";
    private static final String CONTENT = "1. Add the lookup that ignores case.\n2. Cover it with a unit test.";
    private static final String SERVED_SHA256 = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08";
    private static final List<String> FILE_SCOPE = List.of("backend/src/main/java/com/example/", "README.md");

    @Mock
    private AgentPlanRepository agentPlanRepository;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private AgentRunMapper agentRunMapper;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private CommentService commentService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private BoardAccessService boardAccessService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private AgentPlanServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final User agent = User.builder().id(agentId).kind(UserKind.AGENT).build();

    @BeforeEach
    void setUp() {
        AgentRunProperties properties = new AgentRunProperties();
        properties.setAllowedRepositories(List.of("korurlabs/other", ALLOWED_REPOSITORY));
        service = new AgentPlanServiceImpl(agentPlanRepository, agentRunQueryService, new AgentRunValidator(loggingService),
                properties, agentRunMapper, ticketQueryService, commentService, Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService, agentValidator, boardAccessService, organizationMemberQueryService,
                applicationEventPublisher);
    }

    // ---------- fixtures ----------

    private AgentRun runOfAgent(AgentRunKind kind, AgentRunState state) {
        AgentRun run = AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentId)
                .kind(kind)
                .state(state)
                .servedSha256(SERVED_SHA256)
                .build();
        when(agentRunQueryService.getRunOfAgent(agent, run.getId())).thenReturn(run);
        return run;
    }

    private Ticket liveTicket() {
        Ticket ticket = Ticket.builder().id(ticketId).key(TICKET_KEY).status(TicketStatus.IN_PROGRESS).build();
        when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private void lockedWhileRunning(AgentRun run, AgentRunState storedState) {
        when(ticketQueryService.lockForUpdate(ticketId)).thenReturn(true);
        when(agentRunQueryService.getStoredState(run)).thenReturn(storedState);
    }

    private void storesVersionAfter(int highestVersion) {
        when(agentPlanRepository.supersede(ticketId, AgentPlanState.PROPOSED, AgentPlanState.SUPERSEDED, NOW))
                .thenReturn(1);
        when(agentPlanRepository.findMaxVersionNumber(ticketId)).thenReturn(highestVersion);
    }

    private static AgentPlanSubmitRequest request(String repository, List<String> fileScope) {
        return new AgentPlanSubmitRequest(repository, CONTENT, fileScope);
    }

    private void assertNothingStored() {
        verify(agentPlanRepository, never()).supersede(any(), any(), any(), any());
        verify(agentPlanRepository, never()).saveAndFlush(any());
        verifyNoInteractions(commentService);
    }

    // ---------- submit ----------

    @Test
    void submit_runningPlanRun_storesTheNextVersionAndCommentsThatItWaitsForApproval() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.RUNNING);
        lockedWhileRunning(run, AgentRunState.RUNNING);
        Ticket ticket = liveTicket();
        storesVersionAfter(1);
        when(agentPlanRepository.saveAndFlush(any(AgentPlan.class)))
                .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));
        AgentPlanVersionResponse response = new AgentPlanVersionResponse(UUID.randomUUID(), 2,
                FileHashUtil.sha256Hex(CONTENT.getBytes(StandardCharsets.UTF_8)), AgentPlanState.PROPOSED);
        when(agentRunMapper.toPlanVersionResponse(any(AgentPlan.class))).thenReturn(response);

        AgentPlanVersionResponse result = service.submit(agent, run.getId(), request(REQUESTED_REPOSITORY, FILE_SCOPE));

        assertThat(result).isEqualTo(response);
        ArgumentCaptor<AgentPlan> stored = ArgumentCaptor.forClass(AgentPlan.class);
        InOrder order = inOrder(ticketQueryService, agentRunQueryService, agentPlanRepository);
        order.verify(ticketQueryService).lockForUpdate(ticketId);
        order.verify(agentRunQueryService).getStoredState(run);
        order.verify(agentPlanRepository).supersede(ticketId, AgentPlanState.PROPOSED, AgentPlanState.SUPERSEDED,
                NOW);
        order.verify(agentPlanRepository).saveAndFlush(stored.capture());
        AgentPlan plan = stored.getValue();
        assertThat(plan.getVersionNumber()).isEqualTo(2);
        assertThat(plan.getState()).isEqualTo(AgentPlanState.PROPOSED);
        assertThat(plan.getRepositoryFullName()).isEqualTo(ALLOWED_REPOSITORY);
        assertThat(plan.getOrganizationId()).isEqualTo(organizationId);
        assertThat(plan.getTicketId()).isEqualTo(ticketId);
        assertThat(plan.getAgentUserId()).isEqualTo(agentId);
        assertThat(plan.getRunId()).isEqualTo(run.getId());
        assertThat(plan.getContent()).isEqualTo(CONTENT);
        assertThat(plan.getContentSha256())
                .isEqualTo(FileHashUtil.sha256Hex(CONTENT.getBytes(StandardCharsets.UTF_8)));
        assertThat(plan.getTicketSha256()).isEqualTo(SERVED_SHA256);
        assertThat(plan.getFileScope()).containsExactlyElementsOf(FILE_SCOPE);
        verify(commentService).createAgentComment(agent, ticket,
                String.format(AgentRunConstant.COMMENT_PLAN_WAITING, 2, TICKET_KEY));
    }

    @Test
    void submit_runOfAnotherAgent_rethrowsTheRefusalAndStoresNothing() {
        UUID runId = UUID.randomUUID();
        ForbiddenException refused = new ForbiddenException(ExceptionDomainKayaError.AGW_RUN_OF_ANOTHER_AGENT);
        when(agentRunQueryService.getRunOfAgent(agent, runId)).thenThrow(refused);

        assertThatThrownBy(() -> service.submit(agent, runId, request(REQUESTED_REPOSITORY, FILE_SCOPE)))
                .isSameAs(refused);
        assertNothingStored();
    }

    @Test
    void submit_buildRun_throwsConflictAndStoresNothing() {
        AgentRun run = runOfAgent(AgentRunKind.BUILD, AgentRunState.RUNNING);

        assertThatThrownBy(() -> service.submit(agent, run.getId(), request(REQUESTED_REPOSITORY, FILE_SCOPE)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_022"));
        assertNothingStored();
    }

    @Test
    void submit_planRunNotRunning_throwsConflictAndStoresNothing() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.SUCCEEDED);

        assertThatThrownBy(() -> service.submit(agent, run.getId(), request(REQUESTED_REPOSITORY, FILE_SCOPE)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019"));
        assertNothingStored();
    }

    @Test
    void submit_repositoryNotAllowed_throwsValidationAndStoresNothing() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.RUNNING);

        assertThatThrownBy(() -> service.submit(agent, run.getId(), request("someone/else", FILE_SCOPE)))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_009"));
        assertNothingStored();
    }

    @Test
    void submit_fileScopeLeavingTheRepository_throwsValidationAndStoresNothing() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.RUNNING);

        assertThatThrownBy(() -> service.submit(agent, run.getId(),
                request(REQUESTED_REPOSITORY, List.of("README.md", "../secrets"))))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_006"));
        assertNothingStored();
    }

    @Test
    void submit_ticketGone_throwsConflictAndStoresNothing() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.RUNNING);
        when(ticketQueryService.lockForUpdate(ticketId)).thenReturn(false);

        assertThatThrownBy(() -> service.submit(agent, run.getId(), request(REQUESTED_REPOSITORY, FILE_SCOPE)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_018"));
        assertNothingStored();
        verify(agentRunQueryService, never()).getStoredState(any());
    }

    // A person's cancel can commit between the first read of the run and the submit's lock of the ticket
    // row; the state read again under that lock refuses the submit, so a cancelled run keeps no version.
    @Test
    void submit_runCancelledBeforeTheTicketLock_throwsConflictAndStoresNothing() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.RUNNING);
        lockedWhileRunning(run, AgentRunState.CANCELLED);

        assertThatThrownBy(() -> service.submit(agent, run.getId(), request(REQUESTED_REPOSITORY, FILE_SCOPE)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019");
                    assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_STATE, "CANCELLED");
                });
        assertNothingStored();
        verify(ticketQueryService, never()).findEntityById(any());
    }

    // Two submits of one ticket can read the same highest version; the unique number refuses the second.
    @Test
    void submit_versionStoredInParallel_throwsConflictAndCommentsNothing() {
        AgentRun run = runOfAgent(AgentRunKind.PLAN, AgentRunState.RUNNING);
        lockedWhileRunning(run, AgentRunState.RUNNING);
        liveTicket();
        storesVersionAfter(1);
        when(agentPlanRepository.saveAndFlush(any(AgentPlan.class))).thenThrow(new DataIntegrityViolationException(
                "violation", new ConstraintViolationException("violation", new SQLException("duplicate"),
                        AgentRunConstant.PLAN_VERSION_UNIQUE_CONSTRAINT)));

        assertThatThrownBy(() -> service.submit(agent, run.getId(), request(REQUESTED_REPOSITORY, FILE_SCOPE)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_024"));
        verifyNoInteractions(commentService);
    }

    // ---------- decide ----------

    private final UUID boardId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID deciderId = UUID.randomUUID();

    private User deciderWithRole(OrganizationMemberRole role) {
        OrganizationMember member = mock(OrganizationMember.class);
        when(member.getRole()).thenReturn(role);
        when(organizationMemberQueryService.findMember(organizationId, deciderId)).thenReturn(Optional.of(member));
        return User.builder().id(deciderId).kind(UserKind.HUMAN).build();
    }

    private AgentPlan proposedPlan(int versionNumber, int latestVersionNumber) {
        Ticket ticket = Ticket.builder().id(ticketId).key(TICKET_KEY).status(TicketStatus.IN_PROGRESS)
                .board(Board.builder().id(boardId).organizationId(organizationId).build()).build();
        when(ticketQueryService.lockForUpdate(ticketId)).thenReturn(true);
        when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
        AgentPlan plan = AgentPlan.builder().id(planId).organizationId(organizationId).ticketId(ticketId)
                .agentUserId(agentId).versionNumber(versionNumber).state(AgentPlanState.PROPOSED).build();
        when(agentPlanRepository.findByIdForUpdate(planId)).thenReturn(Optional.of(plan));
        when(agentPlanRepository.findMaxVersionNumber(ticketId)).thenReturn(latestVersionNumber);
        return plan;
    }

    private void assertPlanUnchanged(AgentPlan plan) {
        assertThat(plan.getState()).isEqualTo(AgentPlanState.PROPOSED);
        assertThat(plan.getDecidedByUserId()).isNull();
        assertThat(plan.getDecidedAt()).isNull();
        verify(agentPlanRepository, never()).saveAndFlush(any());
        verifyNoInteractions(applicationEventPublisher);
    }

    @Test
    void decide_approveNewestProposedVersion_storesTheDecisionAndAnnouncesIt() {
        User decider = deciderWithRole(OrganizationMemberRole.ADMIN);
        AgentPlan plan = proposedPlan(2, 2);
        when(agentPlanRepository.saveAndFlush(any(AgentPlan.class)))
                .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

        service.decide(decider, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(2, AgentPlanDecision.APPROVE, null));

        assertThat(plan.getState()).isEqualTo(AgentPlanState.APPROVED);
        assertThat(plan.getDecidedByUserId()).isEqualTo(deciderId);
        assertThat(plan.getDecidedAt()).isEqualTo(NOW);
        assertThat(plan.getDecisionComment()).isNull();
        verify(agentValidator).ensureCallerIsNotAgent(decider, AgentConstant.ACTION_AGENT_PLAN_DECIDE);
        verify(boardAccessService).verifyBoardAccess(organizationId, boardId, deciderId, BoardMemberRole.MEMBER);
        verify(applicationEventPublisher).publishEvent(new AgentPlanDecidedEvent(organizationId, ticketId, planId));
    }

    @Test
    void decide_rejectWithComment_storesTheTrimmedCommentForTheNextPlanRun() {
        User decider = deciderWithRole(OrganizationMemberRole.OWNER);
        AgentPlan plan = proposedPlan(1, 1);
        when(agentPlanRepository.saveAndFlush(any(AgentPlan.class)))
                .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

        service.decide(decider, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(1, AgentPlanDecision.REJECT, "  Keep the public signature.  "));

        assertThat(plan.getState()).isEqualTo(AgentPlanState.REJECTED);
        assertThat(plan.getDecisionComment()).isEqualTo("Keep the public signature.");
        verify(applicationEventPublisher).publishEvent(new AgentPlanDecidedEvent(organizationId, ticketId, planId));
    }

    @Test
    void decide_rejectWithBlankComment_answersUnprocessableAndLeavesThePlanUnchanged() {
        User decider = deciderWithRole(OrganizationMemberRole.ADMIN);
        AgentPlan plan = proposedPlan(1, 1);

        assertThatThrownBy(() -> service.decide(decider, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(1, AgentPlanDecision.REJECT, "   ")))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_007"));
        assertPlanUnchanged(plan);
    }

    // A person must never approve a version an agent replaced while they read it.
    @Test
    void decide_versionIsNotTheNewest_answersConflictAndLeavesThePlanUnchanged() {
        User decider = deciderWithRole(OrganizationMemberRole.ADMIN);
        AgentPlan plan = proposedPlan(1, 2);

        assertThatThrownBy(() -> service.decide(decider, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(1, AgentPlanDecision.APPROVE, null)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_030"));
        assertPlanUnchanged(plan);
    }

    @Test
    void decide_versionAlreadyDecided_answersConflictAndLeavesTheDecision() {
        User decider = deciderWithRole(OrganizationMemberRole.ADMIN);
        AgentPlan plan = proposedPlan(1, 1);
        plan.setState(AgentPlanState.REJECTED);

        assertThatThrownBy(() -> service.decide(decider, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(1, AgentPlanDecision.APPROVE, null)))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_030"));
        assertThat(plan.getState()).isEqualTo(AgentPlanState.REJECTED);
        verify(agentPlanRepository, never()).saveAndFlush(any());
    }

    @Test
    void decide_boardMemberWhoIsNoAdmin_isForbiddenBeforeThePlanIsRead() {
        User decider = deciderWithRole(OrganizationMemberRole.MEMBER);

        assertThatThrownBy(() -> service.decide(decider, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(1, AgentPlanDecision.APPROVE, null)))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("GEN_SEC_003"));
        verifyNoInteractions(agentPlanRepository, ticketQueryService, applicationEventPublisher);
    }

    @Test
    void decide_agentCaller_isRefusedBeforeAnyRead() {
        User caller = User.builder().id(agentId).kind(UserKind.AGENT).build();
        ForbiddenException refused = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
        doThrow(refused).when(agentValidator).ensureCallerIsNotAgent(caller, AgentConstant.ACTION_AGENT_PLAN_DECIDE);

        assertThatThrownBy(() -> service.decide(caller, organizationId, boardId, ticketId, planId,
                new AgentPlanDecisionRequest(1, AgentPlanDecision.APPROVE, null)))
                .isSameAs(refused);
        verifyNoInteractions(organizationMemberQueryService, agentPlanRepository, ticketQueryService,
                applicationEventPublisher);
    }
}
