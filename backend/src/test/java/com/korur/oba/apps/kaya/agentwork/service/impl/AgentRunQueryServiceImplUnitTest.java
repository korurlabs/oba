package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunExceptionLogConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunQueryServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentWaitingTicket;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunJournalRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunUnapprovedActionsRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentTicketRef;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPushAllowanceReason;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketOrDutyLock;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.dutyaction.dto.projection.UnapprovedDutyActionProjection;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionProposalQueryService;
import com.korur.oba.apps.kaya.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.kaya.dutyjournal.service.DutyJournalQueryService;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentRunQueryServiceImplUnitTest {

    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";
    private static final String REPOSITORY = "korurlabs/sandbox";
    private static final String BRANCH = "claude/ops-12";
    private static final Instant DEADLINE = Instant.parse("2026-12-28T17:01:00Z");
    private static final int MAX_PUSHES = 3;
    private static final String SESSION_ID = "session_01BuildRun";
    private static final String PLAN_SESSION_ID = "session_01PlanRun";
    private static final String NEXT_BUILD_SESSION_ID = "session_01NextBuildRun";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private AgentRunMapper agentRunMapper;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private GithubClient githubClient;
    @Mock
    private AgentChatInputQueryService agentChatInputQueryService;
    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private DutyJournalQueryService dutyJournalQueryService;
    @Mock
    private DutyActionProposalQueryService dutyActionProposalQueryService;

    private final AgentPullRequestProperties agentPullRequestProperties = new AgentPullRequestProperties();
    private final AgentRunProperties agentRunProperties = new AgentRunProperties();

    private AgentRunQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentRunQueryServiceImpl(agentRunRepository, agentTicketReader,
                agentPlanVersionRepository, agentPlanReader, agentRunMapper,
                userQueryService, new AgentRunValidator(agentRunRepository, loggingService),
                agentPullRequestRepository, agentPullRequestProperties, agentRunProperties, githubApprovalsClient,
                githubClient, loggingService, agentChatInputQueryService, dutyQueryService,
                dutyJournalQueryService,
                dutyActionProposalQueryService,
                new AgentRunTicketOrDutyLock(new AgentTicketLock(agentTicketReader), dutyQueryService));
        agentPullRequestProperties.setMaxFixRuns(MAX_PUSHES);
    }

    private AgentTicketView ticket(String key, String title, String description) {
        return new AgentTicketView(ticketId, key, title, description, AgentTicketStage.IN_PROGRESS, false,
                UUID.randomUUID(), organizationId, false);
    }

    /**
     * The oldest queued run of the calling agent that waits for no other ticket is mapped without its session link, as
     * an agent session may read no session.
     */
    @Test
    void findNext_queuedRun_mapsItWithoutItsSessionLink() {
        UUID agentId = UUID.randomUUID();
        User agent = User.builder().id(agentId).kind(UserKind.AGENT)
                .profile(UserProfile.builder().firstName("Builder").build())
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(ticketId)
                .agentUserId(agentId).kind(AgentRunKind.PLAN).state(AgentRunState.QUEUED).build();
        when(agentRunRepository
                .findFirstByOrganizationIdAndAgentUserIdAndStateAndKindNotAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
                        organizationId, agentId, AgentRunState.QUEUED, AgentRunKind.DUTY))
                .thenReturn(Optional.of(run));
        AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, "Builder", AgentRunKind.PLAN,
                AgentRunState.QUEUED, null, null, null, false, null, null, null, null, null, null, null, null);
        when(agentRunMapper.toNextResponse(run)).thenReturn(response);

        assertThat(service.findNext(agent)).contains(response);
        verify(agentRunMapper, never()).toResponse(any());
    }

    @Nested
    @DisplayName("Locking a running duty run to write for its duty")
    class LockRunningDutyRun {

        private final UUID dutyId = UUID.randomUUID();
        private final User agent = agentIn(organizationId);

        @Test
        @DisplayName("A running duty run whose duty is active and belongs to its agent is returned")
        void runningRunOfAnActiveDuty_isReturned() {
            // Arrange: the agent's duty run is running, and its duty is active for that agent.
            AgentRun dutyRun = aStoredDutyRunThatIs(AgentRunState.RUNNING);
            theRunIsStillAfterTheLocks(dutyRun, AgentRunState.RUNNING);
            theDutyAfterTheLocksIs(DutyStatus.ACTIVE);

            // Act: the run is locked to write for its duty.
            AgentRun lockedRun = service.lockRunningDutyRun(agent, dutyRun.getId());

            // Assert: the caller gets the run.
            assertThat(lockedRun).isSameAs(dutyRun);
        }

        @Test
        @DisplayName("A run that works on a ticket is refused with KAY_AGW_053, and nothing is locked")
        void ticketRun_isRefusedWithoutALock() {
            // Arrange: the agent's run is running and works on a ticket.
            AgentRun ticketRun = AgentPullRequestMocks.run(organizationId, ticketId, agent.getId(),
                    AgentRunKind.BUILD, AgentRunState.RUNNING);
            when(agentRunRepository.findByIdAndOrganizationId(ticketRun.getId(), organizationId))
                    .thenReturn(Optional.of(ticketRun));

            // Act: the run is asked to write for a duty.
            Throwable refusal = catchThrowable(() -> service.lockRunningDutyRun(agent, ticketRun.getId()));

            // Assert: it is refused, and neither a ticket, a duty nor the run is locked.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_053"));
            verifyNoInteractions(agentTicketReader, dutyQueryService);
            verify(agentRunRepository, never()).lockByIdAndOrganizationId(any(), any());
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, mode = EnumSource.Mode.EXCLUDE, names = "RUNNING")
        @DisplayName("A duty run that is not running is refused with KAY_AGW_019, and nothing is locked")
        void runNotRunning_isRefusedWithoutALock(AgentRunState state) {
            // Arrange: the agent's duty run waits or has ended.
            AgentRun dutyRun = aStoredDutyRunThatIs(state);

            // Act: the run is asked to write for its duty.
            Throwable refusal = catchThrowable(() -> service.lockRunningDutyRun(agent, dutyRun.getId()));

            // Assert: it is refused, and neither the duty nor the run is locked.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019"));
            verifyNoInteractions(dutyQueryService);
            verify(agentRunRepository, never()).lockByIdAndOrganizationId(any(), any());
        }

        @Test
        @DisplayName("A run that ended while the call waited is refused with KAY_AGW_019, and its duty is not read")
        void runEndedDuringTheWait_isRefusedWithoutReadingTheDuty() {
            // Arrange: the run is running when first read, and cancelled once the locks are taken.
            AgentRun dutyRun = aStoredDutyRunThatIs(AgentRunState.RUNNING);
            theRunIsStillAfterTheLocks(dutyRun, AgentRunState.CANCELLED);

            // Act: the run is asked to write for its duty.
            Throwable refusal = catchThrowable(() -> service.lockRunningDutyRun(agent, dutyRun.getId()));

            // Assert: the ended run is refused, whatever its duty is.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019"));
            verify(dutyQueryService, never()).findDuty(any(), any());
        }

        @Test
        @DisplayName("The duty is locked before the run, and both before the state and the duty are read")
        void runningRun_locksTheDutyThenTheRunBeforeReading() {
            // Arrange: a running duty run whose duty is active for its agent.
            AgentRun dutyRun = aStoredDutyRunThatIs(AgentRunState.RUNNING);
            theRunIsStillAfterTheLocks(dutyRun, AgentRunState.RUNNING);
            theDutyAfterTheLocksIs(DutyStatus.ACTIVE);

            // Act: the run is locked to write for its duty.
            service.lockRunningDutyRun(agent, dutyRun.getId());

            // Assert
            // The duty row comes first, as when a run ends, and the checks read only what is locked.
            InOrder order = inOrder(dutyQueryService, agentRunRepository);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyId);
            order.verify(agentRunRepository).lockByIdAndOrganizationId(dutyRun.getId(), organizationId);
            order.verify(agentRunRepository).findStateById(dutyRun.getId());
            order.verify(dutyQueryService).findDuty(organizationId, dutyId);
            // The duty was read only that once, so never before the locks.
            verify(dutyQueryService, times(1)).findDuty(any(), any());
        }

        @Test
        @DisplayName("A duty that is stopped once the locks are taken refuses with KAY_AGW_054, and the run stays")
        void dutyStoppedAfterTheLocks_isRefusedAndTheRunIsNotChanged() {
            // Arrange: the run is running, but its duty is stopped when it is read under the locks.
            AgentRun dutyRun = aStoredDutyRunThatIs(AgentRunState.RUNNING);
            theRunIsStillAfterTheLocks(dutyRun, AgentRunState.RUNNING);
            theDutyAfterTheLocksIs(DutyStatus.STOPPED);

            // Act: the run is asked to write for its duty.
            Throwable refusal = catchThrowable(() -> service.lockRunningDutyRun(agent, dutyRun.getId()));

            // Assert
            // The write is refused.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_054"));
            // The run is still running with no end, and was only read and locked.
            assertThat(dutyRun.getState()).isEqualTo(AgentRunState.RUNNING);
            assertThat(dutyRun.getFinishedAt()).isNull();
            assertThat(dutyRun.getFailureReason()).isNull();
            verify(agentRunRepository).findByIdAndOrganizationId(dutyRun.getId(), organizationId);
            verify(agentRunRepository).lockByIdAndOrganizationId(dutyRun.getId(), organizationId);
            verify(agentRunRepository).findStateById(dutyRun.getId());
            verifyNoMoreInteractions(agentRunRepository);
        }

        @Test
        @DisplayName("The run of another agent of the organization is refused with KAY_AGW_001, and nothing is locked")
        void runOfAnotherAgent_isForbiddenWithoutALock() {
            // Arrange: a running duty run belongs to the agent, and another agent of the organization calls.
            AgentRun dutyRun = aStoredDutyRunThatIs(AgentRunState.RUNNING);
            User otherAgent = agentIn(organizationId);

            // Act: the other agent asks to write for the duty.
            Throwable refusal = catchThrowable(() -> service.lockRunningDutyRun(otherAgent, dutyRun.getId()));

            // Assert: the call is forbidden, and neither the duty nor the run is locked.
            assertThat(refusal).isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_001"));
            verifyNoInteractions(dutyQueryService);
            verify(agentRunRepository, never()).lockByIdAndOrganizationId(any(), any());
        }

        @Test
        @DisplayName("A run the caller's organization does not have is refused with KAY_AGW_012, and nothing is locked")
        void runNotInTheOrganization_isNotFoundWithoutALock() {
            // Arrange: the agent's organization has no run with the id.
            UUID unknownRunId = UUID.randomUUID();
            when(agentRunRepository.findByIdAndOrganizationId(unknownRunId, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the agent asks to write for the duty of that run.
            Throwable refusal = catchThrowable(() -> service.lockRunningDutyRun(agent, unknownRunId));

            // Assert: the run is not found, and neither a duty nor a run is locked.
            assertThat(refusal).isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
            verifyNoInteractions(dutyQueryService);
            verify(agentRunRepository, never()).lockByIdAndOrganizationId(any(), any());
        }

        // A run of the agent's duty, stored in the agent's organization in the given state.
        private AgentRun aStoredDutyRunThatIs(AgentRunState state) {
            AgentRun dutyRun = AgentPullRequestMocks.run(organizationId, null, agent.getId(), AgentRunKind.DUTY,
                    state);
            dutyRun.setDutyId(dutyId);
            when(agentRunRepository.findByIdAndOrganizationId(dutyRun.getId(), organizationId))
                    .thenReturn(Optional.of(dutyRun));
            return dutyRun;
        }

        // The run's row is locked, and this is the state read once it is.
        private void theRunIsStillAfterTheLocks(AgentRun dutyRun, AgentRunState storedState) {
            when(agentRunRepository.lockByIdAndOrganizationId(dutyRun.getId(), organizationId))
                    .thenReturn(Optional.of(dutyRun.getId()));
            when(agentRunRepository.findStateById(dutyRun.getId())).thenReturn(Optional.of(storedState));
        }

        // The duty of the run, which still names the agent, in the given status.
        private void theDutyAfterTheLocksIs(DutyStatus status) {
            Duty duty = Duty.builder().id(dutyId).agentUserId(agent.getId()).status(status).build();
            when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.of(duty));
        }
    }

    @Nested
    @DisplayName("Reading a run of an organization for another domain")
    class GetRunOfOrganization {

        private final UUID runId = UUID.randomUUID();

        @Test
        @DisplayName("The run is returned whichever agent it belongs to")
        void runOfTheOrganization_isReturned() {
            // Arrange: the organization has the run of some agent.
            AgentRun run = AgentRun.builder().id(runId).organizationId(organizationId)
                    .agentUserId(UUID.randomUUID()).build();
            when(agentRunRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.of(run));

            // Act: the run is read.
            AgentRun found = service.getRunOfOrganization(organizationId, runId);

            // Assert: the caller gets the run.
            assertThat(found).isSameAs(run);
        }

        @Test
        @DisplayName("A run the organization does not have is refused with KAY_AGW_012")
        void missingRun_isRefused() {
            // Arrange: the organization has no such run.
            when(agentRunRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.empty());

            // Act: the run is read.
            Throwable refusal = catchThrowable(() -> service.getRunOfOrganization(organizationId, runId));

            // Assert: it is refused.
            assertThat(refusal).isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
        }
    }

    @Nested
    @DisplayName("Finding the agent's next run")
    class FindNext {

        @Test
        @DisplayName("A queued ticket run is the next run, and no duty run is looked for")
        void queuedTicketRun_isReturnedWithoutLookingForADutyRun() {
            // Arrange: the agent has a queued run on a ticket.
            User agent = agentIn(organizationId);
            AgentRun ticketRun = AgentPullRequestMocks.run(organizationId, ticketId, agent.getId(),
                    AgentRunKind.BUILD, AgentRunState.QUEUED);
            oldestQueuedTicketRunIs(agent, Optional.of(ticketRun));
            AgentRunResponse ticketRunAnswer = AgentRunResponse.builder().id(ticketRun.getId()).build();
            when(agentRunMapper.toNextResponse(ticketRun)).thenReturn(ticketRunAnswer);

            // Act: the agent's session asks for its next run.
            Optional<AgentRunResponse> nextRun = service.findNext(agent);

            // Assert: the session gets the ticket run, and the duty runs were not read.
            assertThat(nextRun).contains(ticketRunAnswer);
            verify(agentRunRepository, never()).findFirstByOrganizationIdAndAgentUserIdAndStateAndKindOrderByCreatedAtAsc(
                    any(), any(), any(), any());
        }

        @Test
        @DisplayName("Without a queued ticket run, the oldest queued duty run is the next run")
        void noTicketRunQueued_returnsTheDutyRun() {
            // Arrange
            // No run on a ticket waits for the agent.
            User agent = agentIn(organizationId);
            oldestQueuedTicketRunIs(agent, Optional.empty());
            // A duty run of the agent is queued.
            AgentRun dutyRun = AgentPullRequestMocks.run(organizationId, null, agent.getId(), AgentRunKind.DUTY,
                    AgentRunState.QUEUED);
            when(agentRunRepository.findFirstByOrganizationIdAndAgentUserIdAndStateAndKindOrderByCreatedAtAsc(
                    organizationId, agent.getId(), AgentRunState.QUEUED, AgentRunKind.DUTY))
                    .thenReturn(Optional.of(dutyRun));
            AgentRunResponse dutyRunAnswer = AgentRunResponse.builder().id(dutyRun.getId()).build();
            when(agentRunMapper.toNextResponse(dutyRun)).thenReturn(dutyRunAnswer);

            // Act: the agent's session asks for its next run.
            Optional<AgentRunResponse> nextRun = service.findNext(agent);

            // Assert: the session gets the duty run.
            assertThat(nextRun).contains(dutyRunAnswer);
        }

        @Test
        @DisplayName("An agent without a queued ticket run or duty run has no next run")
        void nothingQueued_returnsNoRun() {
            // Arrange
            // No run on a ticket waits for the agent.
            User agent = agentIn(organizationId);
            oldestQueuedTicketRunIs(agent, Optional.empty());
            // No duty run waits either.
            when(agentRunRepository.findFirstByOrganizationIdAndAgentUserIdAndStateAndKindOrderByCreatedAtAsc(
                    organizationId, agent.getId(), AgentRunState.QUEUED, AgentRunKind.DUTY))
                    .thenReturn(Optional.empty());

            // Act: the agent's session asks for its next run.
            Optional<AgentRunResponse> nextRun = service.findNext(agent);

            // Assert: there is nothing for the session to start.
            assertThat(nextRun).isEmpty();
        }

        // The agent's oldest queued run on a ticket that waits for no other ticket, or none.
        private void oldestQueuedTicketRunIs(User agent, Optional<AgentRun> ticketRun) {
            when(agentRunRepository
                    .findFirstByOrganizationIdAndAgentUserIdAndStateAndKindNotAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
                            organizationId, agent.getId(), AgentRunState.QUEUED, AgentRunKind.DUTY))
                    .thenReturn(ticketRun);
        }
    }

    @Nested
    @DisplayName("Reading the brief of a run")
    class GetBrief {

        @Test
        @DisplayName("A duty run gets the goal, workflow, journal and unapproved actions of its duty, and no ticket")
        void dutyRun_servesTheGoalJournalAndUnapprovedActionsOfItsDuty(@Mock UnapprovedDutyActionProjection action) {
            // Arrange
            // The agent's session has started a run of a duty.
            User agent = agentIn(organizationId);
            AgentRun dutyRun = aRunningRun(agent, null, AgentRunKind.DUTY);
            dutyRun.setDutyId(UUID.randomUUID());
            // The duty names its goal and its own workflow.
            Duty duty = Duty.builder().id(dutyRun.getDutyId()).goal("Sample goal").workflowName("sample-workflow")
                    .build();
            when(dutyQueryService.findDuty(organizationId, dutyRun.getDutyId())).thenReturn(Optional.of(duty));
            // An earlier run of the duty wrote an entry in its journal.
            List<DutyJournalEntry> entries = List.of(DutyJournalEntry.builder().observation("Sample text").build());
            when(dutyJournalQueryService.findLatestEntries(organizationId, dutyRun.getDutyId())).thenReturn(entries);
            AgentRunJournalRef journal = AgentRunJournalRef.builder().notice("Sample notice").build();
            when(agentRunMapper.toJournalRef(entries)).thenReturn(journal);
            // An action an earlier run of the duty proposed was not approved.
            when(dutyActionProposalQueryService.findLatestUnapprovedActions(organizationId, dutyRun.getDutyId()))
                    .thenReturn(List.of(action));
            AgentRunUnapprovedActionsRef actions = AgentRunUnapprovedActionsRef.builder().notice("Sample").build();
            when(agentRunMapper.toUnapprovedActionsRef(List.of(action))).thenReturn(actions);

            // Act: the agent's session asks for the brief.
            AgentRunBriefResponse brief = service.getBrief(agent, dutyRun.getId());

            // Assert
            // The brief names the run, its people and the work of the duty, and leaves the rest empty.
            assertThat(brief).isEqualTo(AgentRunBriefResponse.builder().runId(dutyRun.getId()).kind(AgentRunKind.DUTY)
                    .deadlineAt(DEADLINE).agentUserId(agent.getId()).agentName("Builder").ownerName("Ada Lovelace")
                    .workflowPath(".agents/workflows/sample-workflow.md").goal("Sample goal").ticket(null)
                    .repository(null).branch(null).approvedPlan(null).earlierPlans(List.of()).chatInputs(List.of())
                    .journal(journal).unapprovedActions(actions).build());
            // No ticket, plan or chat input was read.
            verifyNoInteractions(agentTicketReader, agentPlanReader, agentChatInputQueryService);
        }

        @Test
        @DisplayName("The brief of a build run holds its ticket, approved plan, repository and branch, and no goal")
        void buildRun_servesItsTicketAndApprovedPlanWithoutAGoal() {
            // Arrange
            // The agent's session has started a build of an approved plan.
            User agent = agentIn(organizationId);
            AgentRun buildRun = aRunningRun(agent, ticketId, AgentRunKind.BUILD);
            buildRun.setPlanId(planId);
            AgentTicketRef servedTicket = theOpenTicketOf(buildRun);
            // The plan a person approved names the repository.
            AgentPlanVersionView approvedPlan = new AgentPlanVersionView(
                    AgentPlanVersion.builder().repositoryFullName(REPOSITORY).build(), "Plan text", null, null, null,
                    List.of());
            when(agentPlanReader.find(planId)).thenReturn(Optional.of(approvedPlan));
            AgentPlanVersionRef servedPlan = AgentPlanVersionRef.builder().versionNumber(2).build();
            when(agentRunMapper.toPlanVersionRef(approvedPlan)).thenReturn(servedPlan);

            // Act: the agent's session asks for the brief.
            AgentRunBriefResponse brief = service.getBrief(agent, buildRun.getId());

            // Assert
            // The brief names the ticket, the plan and where to push, and no goal.
            assertThat(brief).isEqualTo(AgentRunBriefResponse.builder().runId(buildRun.getId())
                    .kind(AgentRunKind.BUILD).deadlineAt(DEADLINE).agentUserId(agent.getId()).agentName("Builder")
                    .ownerName("Ada Lovelace").workflowPath(".agents/workflows/agent-run-build.md").goal(null)
                    .ticket(servedTicket).repository(REPOSITORY).branch(BRANCH).approvedPlan(servedPlan)
                    .earlierPlans(List.of()).chatInputs(List.of()).journal(null).build());
            // No duty, journal or unapproved action was read.
            verifyNoInteractions(dutyQueryService, dutyJournalQueryService, dutyActionProposalQueryService);
        }

        @Test
        @DisplayName("The brief of a plan run holds the earlier plans and chat inputs, and no approved plan or goal")
        void planRun_servesEarlierPlansAndChatInputsWithoutAnApprovedPlan() {
            // Arrange
            // The agent's session has started a plan run.
            User agent = agentIn(organizationId);
            AgentRun planRun = aRunningRun(agent, ticketId, AgentRunKind.PLAN);
            AgentTicketRef servedTicket = theOpenTicketOf(planRun);
            // The ticket has an earlier plan, and a person asked something of the agent.
            List<AgentPlanVersionRef> earlierPlans = List.of(AgentPlanVersionRef.builder().versionNumber(1).build());
            when(agentRunMapper.toPlanVersionRefs(List.of())).thenReturn(earlierPlans);
            List<AgentChatInputRef> chatInputs = List.of(AgentChatInputRef.builder().text("Keep it small.").build());
            when(agentChatInputQueryService.findNewestChatInputs(organizationId, ticketId)).thenReturn(chatInputs);

            // Act: the agent's session asks for the brief.
            AgentRunBriefResponse brief = service.getBrief(agent, planRun.getId());

            // Assert: the brief names what a new plan must answer, and no repository, branch, plan or goal.
            assertThat(brief).isEqualTo(AgentRunBriefResponse.builder().runId(planRun.getId()).kind(AgentRunKind.PLAN)
                    .deadlineAt(DEADLINE).agentUserId(agent.getId()).agentName("Builder").ownerName("Ada Lovelace")
                    .workflowPath(".agents/workflows/agent-run-plan.md").goal(null).ticket(servedTicket)
                    .repository(null).branch(null).approvedPlan(null).earlierPlans(earlierPlans)
                    .chatInputs(chatInputs).journal(null).build());
            // No journal or unapproved action was read.
            verifyNoInteractions(dutyJournalQueryService, dutyActionProposalQueryService);
        }

        // A started run of the agent, whose owner is a person with a name.
        private AgentRun aRunningRun(User agent, UUID ticketOfRun, AgentRunKind kind) {
            AgentRun run = AgentPullRequestMocks.run(organizationId, ticketOfRun, agent.getId(), kind,
                    AgentRunState.RUNNING);
            run.setDeadlineAt(DEADLINE);
            when(agentRunRepository.findByIdAndOrganizationId(run.getId(), organizationId))
                    .thenReturn(Optional.of(run));
            User owner = User.builder().id(run.getAgentOwnerUserId()).build();
            when(userQueryService.getUserEntityById(run.getAgentOwnerUserId())).thenReturn(owner);
            when(agentRunMapper.toDisplayName(agent)).thenReturn("Builder");
            when(agentRunMapper.toDisplayName(owner)).thenReturn("Ada Lovelace");
            return run;
        }

        // The run's ticket is open, and this is how the brief serves it.
        private AgentTicketRef theOpenTicketOf(AgentRun run) {
            AgentTicketView openTicket = ticket("OPS-12", TITLE, DESCRIPTION);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(openTicket));
            AgentTicketRef servedTicket = AgentTicketRef.builder().id(ticketId).key("OPS-12").build();
            when(agentRunMapper.toTicketRef(openTicket, run)).thenReturn(servedTicket);
            return servedTicket;
        }
    }

    // ---------- push allowance ----------

    /** An agent of the organization. */
    private static User agentIn(UUID agentOrganizationId) {
        return User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(agentOrganizationId).build()).build();
    }

    /**
     * An open pull request on the branch, opened by a build run of the agent from {@link #SESSION_ID} that
     * Kaya can still find, which used the given number of pushes.
     */
    private AgentPullRequest openPullRequestOf(UUID agentUserId, int pushesUsed) {
        AgentRun run = AgentPullRequestMocks.run(organizationId, ticketId, agentUserId, AgentRunKind.BUILD,
                AgentRunState.SUCCEEDED);
        run.setSessionId(SESSION_ID);
        when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(run));
        AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(organizationId, ticketId, run.getId());
        pullRequest.setFixRunsUsed(pushesUsed);
        return pullRequest;
    }

    /** The open agent pull requests the organization has on the branch of the repository. */
    private void branchHas(AgentPullRequest... pullRequests) {
        when(agentPullRequestRepository.findAllOpenByHead(organizationId, REPOSITORY, BRANCH,
                AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequests));
    }

    /**
     * The agent's only running run, of the given kind, on the test ticket and building the test plan, started
     * from {@link #SESSION_ID}.
     */
    private AgentRun runningRunOf(User agent, AgentRunKind kind) {
        AgentRun run = AgentPullRequestMocks.run(organizationId, ticketId, agent.getId(), kind, AgentRunState.RUNNING);
        run.setPlanId(planId);
        run.setSessionId(SESSION_ID);
        when(agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndState(organizationId, agent.getId(),
                AgentRunState.RUNNING)).thenReturn(List.of(run));
        return run;
    }

    /** The approved plan the running run builds, for the given repository. */
    private void planIsFor(String planRepository) {
        when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(AgentPlanVersion.builder()
                .id(planId).organizationId(organizationId).ticketId(ticketId).repositoryFullName(planRepository)
                .build()));
    }

    /** The running run's ticket, still live, with the key its branch is made from. */
    private void ticketHasKey(String key) {
        when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket(key, TITLE, null)));
    }

    /** The query of a push by the given session to the branch of the repository. */
    private static AgentPushAllowanceQueryRequest pushQuery(String repository, String branch, String sessionId) {
        AgentPushAllowanceQueryRequest request = new AgentPushAllowanceQueryRequest();
        request.setRepository(repository);
        request.setBranch(branch);
        request.setSessionId(sessionId);
        return request;
    }

    /**
     * A branch without an open agent pull request that no running run of the agent was served, as the
     * default branch or a colleague's branch is, refuses the push as NOT_OWN_BRANCH with no pushes used.
     */
    @Test
    void findPushAllowance_branchOfNoRunAndNoPullRequest_refusesItAsNotOwnBranch() {
        branchHas();

        assertThat(service.findPushAllowance(agentIn(organizationId), pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_OWN_BRANCH));
    }

    /**
     * The branch a running build run of the agent was served, in the repository of the plan it builds, is
     * allowed as OWN_RUN before the run's finish links its pull request; the repository may differ in case.
     */
    @Test
    void findPushAllowance_branchOfARunningBuildRun_allowsItAsOwnRun() {
        User agent = agentIn(organizationId);
        branchHas();
        runningRunOf(agent, AgentRunKind.BUILD);
        planIsFor("KorurLabs/Sandbox");
        ticketHasKey("OPS-12");

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(true, 0, MAX_PUSHES, AgentPushAllowanceReason.OWN_RUN));
    }

    /**
     * The branch name of a running build run, asked for another repository than the one its plan builds, is
     * not the run's branch and refuses the push as NOT_OWN_BRANCH without reading the ticket.
     */
    @Test
    void findPushAllowance_runBranchInAnotherRepository_refusesItAsNotOwnBranch() {
        User agent = agentIn(organizationId);
        branchHas();
        runningRunOf(agent, AgentRunKind.BUILD);
        planIsFor("korurlabs/other");

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_OWN_BRANCH));
        verifyNoInteractions(agentTicketReader);
    }

    /**
     * A branch that differs from the running run's ticket branch, here only in case, is another git ref and
     * refuses the push as NOT_OWN_BRANCH.
     */
    @Test
    void findPushAllowance_branchOtherThanTheRunsTicketBranch_refusesItAsNotOwnBranch() {
        User agent = agentIn(organizationId);
        when(agentPullRequestRepository.findAllOpenByHead(organizationId, REPOSITORY, "claude/OPS-12",
                AgentPullRequestState.OPEN)).thenReturn(List.of());
        runningRunOf(agent, AgentRunKind.BUILD);
        planIsFor(REPOSITORY);
        ticketHasKey("OPS-12");

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, "claude/OPS-12", SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_OWN_BRANCH));
    }

    /**
     * A running plan run is served no branch, since it proposes a plan and pushes nothing, so its ticket's
     * branch refuses the push as NOT_OWN_BRANCH without reading the plan or the ticket.
     */
    @Test
    void findPushAllowance_onlyARunningPlanRun_refusesItAsNotOwnBranch() {
        User agent = agentIn(organizationId);
        branchHas();
        runningRunOf(agent, AgentRunKind.PLAN);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_OWN_BRANCH));
        verifyNoInteractions(agentPlanVersionRepository, agentTicketReader);
    }

    /**
     * The caller's own open pull request with pushes left allows the push as OWN_PULL_REQUEST and reports
     * how many it used and the most it may get.
     */
    @Test
    void findPushAllowance_ownPullRequestWithPushesLeft_allowsItAndReportsThePushesUsed() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), MAX_PUSHES - 1));
        when(githubApprovalsClient.isConfigured()).thenReturn(true);
        when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(true, MAX_PUSHES - 1, MAX_PUSHES,
                        AgentPushAllowanceReason.OWN_PULL_REQUEST));
    }

    /**
     * The caller's own open pull request that used every push refuses the push as PUSHES_USED, with the
     * count at the maximum for the hook's message.
     */
    @Test
    void findPushAllowance_ownPullRequestThatUsedEveryPush_refusesItAsPushesUsed() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), MAX_PUSHES));

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, MAX_PUSHES, MAX_PUSHES,
                        AgentPushAllowanceReason.PUSHES_USED));
    }

    /**
     * The caller's own open pull request whose head the sweep recorded as changing agent configuration
     * refuses the push as AGENT_CONFIGURATION with the pushes it used, although pushes are left.
     */
    @Test
    void findPushAllowance_ownPullRequestChangingAgentConfiguration_refusesItAsAgentConfiguration() {
        User agent = agentIn(organizationId);
        AgentPullRequest pullRequest = openPullRequestOf(agent.getId(), 1);
        pullRequest.setAgentConfigHeadSha(AgentPullRequestMocks.HEAD_SHA);
        branchHas(pullRequest);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 1, MAX_PUSHES,
                        AgentPushAllowanceReason.AGENT_CONFIGURATION));
    }

    /**
     * The agent's own open pull request with pushes left, but with a head GitHub reported that Kaya could
     * not check, refuses the push as HEAD_NOT_CHECKED: that head was neither counted nor checked, so one
     * more push could go past the cap or bring in agent configuration unseen.
     */
    @Test
    void findPushAllowance_ownPullRequestWithAHeadNotChecked_refusesItAsHeadNotChecked() {
        // Arrange: one push used of three, and a later head GitHub reported is on record as not checked.
        User agent = agentIn(organizationId);
        AgentPullRequest pullRequest = openPullRequestOf(agent.getId(), 1);
        pullRequest.setNotCheckedHeadSha(AgentPullRequestMocks.OTHER_SHA);
        branchHas(pullRequest);

        // Act and assert: refused, with the pushes used so far for the hook's message.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 1, MAX_PUSHES,
                        AgentPushAllowanceReason.HEAD_NOT_CHECKED));
    }

    /**
     * With no approvals App configured, Kaya cannot read any head's files, so it can neither count the
     * agent's pushes nor check them for agent configuration. The agent's own open pull request with pushes
     * left is then refused as HEAD_NOT_CHECKED instead of allowed as OWN_PULL_REQUEST.
     */
    @Test
    void findPushAllowance_approvalsAppNotConfigured_refusesTheOwnPullRequestAsHeadNotChecked() {
        // Arrange: a clean pull request with pushes left, but the approvals App's configuration is blank.
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 0));
        when(githubApprovalsClient.isConfigured()).thenReturn(false);

        // Act and assert: refused, where a configured App would allow it.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.HEAD_NOT_CHECKED));
    }

    /**
     * With the main GitHub App not set up for the organization (a blank private key or App ID, or another
     * organization configured), webhook pushes are not applied and the sweep reads no pull request, so no
     * head is counted or checked. The agent's own open pull request with pushes left is then refused as
     * HEAD_NOT_CHECKED, although the approvals App is configured and no head is on record as not checked.
     */
    @Test
    void findPushAllowance_mainGithubAppNotEnabled_refusesTheOwnPullRequestAsHeadNotChecked() {
        // Arrange: a clean pull request with pushes left and a configured approvals App, but the main App is
        // not set up for the agent's organization.
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 0));
        when(githubApprovalsClient.isConfigured()).thenReturn(true);
        when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

        // Act and assert: refused, where an enabled main App would allow it as OWN_PULL_REQUEST.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.HEAD_NOT_CHECKED));
    }

    /**
     * A pull request that both used every push and changes agent configuration is refused as
     * AGENT_CONFIGURATION, because a person must review that change whatever pushes are left.
     */
    @Test
    void findPushAllowance_pushesUsedAndAgentConfiguration_refusesItAsAgentConfiguration() {
        User agent = agentIn(organizationId);
        AgentPullRequest pullRequest = openPullRequestOf(agent.getId(), MAX_PUSHES);
        pullRequest.setAgentConfigHeadSha(AgentPullRequestMocks.HEAD_SHA);
        branchHas(pullRequest);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, MAX_PUSHES, MAX_PUSHES,
                        AgentPushAllowanceReason.AGENT_CONFIGURATION));
    }

    /**
     * An open pull request whose run belongs to another agent of the organization refuses the push as
     * OTHER_AGENT with a count of 0, even when that agent used every push, so the caller does not learn the
     * other agent's count.
     */
    @Test
    void findPushAllowance_anotherAgentsPullRequest_refusesItAsOtherAgentWithoutItsCount() {
        branchHas(openPullRequestOf(UUID.randomUUID(), MAX_PUSHES));

        assertThat(service.findPushAllowance(agentIn(organizationId), pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES, AgentPushAllowanceReason.OTHER_AGENT));
    }

    /**
     * An open pull request whose run Kaya can no longer find names no agent, so it counts as another
     * agent's and the push is refused as OTHER_AGENT.
     */
    @Test
    void findPushAllowance_runOfThePullRequestGone_refusesItAsOtherAgent() {
        UUID goneRunId = UUID.randomUUID();
        when(agentRunRepository.findById(goneRunId)).thenReturn(Optional.empty());
        branchHas(AgentPullRequestMocks.openPullRequest(organizationId, ticketId, goneRunId));

        assertThat(service.findPushAllowance(agentIn(organizationId), pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES, AgentPushAllowanceReason.OTHER_AGENT));
    }

    /**
     * An agent of another organization reads open pull requests and running runs in its own organization
     * only, so a pull request of this organization on the same repository and branch neither shows nor
     * makes the branch its own: the push is refused as NOT_OWN_BRANCH.
     */
    @Test
    void findPushAllowance_agentOfAnotherOrganization_readsOnlyItsOwnOrganization() {
        UUID otherOrganizationId = UUID.randomUUID();
        User agent = agentIn(otherOrganizationId);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_OWN_BRANCH));
        verify(agentPullRequestRepository).findAllOpenByHead(otherOrganizationId, REPOSITORY, BRANCH,
                AgentPullRequestState.OPEN);
        verify(agentRunRepository).findAllByOrganizationIdAndAgentUserIdAndState(otherOrganizationId, agent.getId(),
                AgentRunState.RUNNING);
        verify(agentPullRequestRepository, never()).findAllOpenByHead(organizationId, REPOSITORY, BRANCH,
                AgentPullRequestState.OPEN);
    }

    /**
     * A caller that is not an agent has no agent organization; only agents are held to their own branches
     * and a person takes a pull request over after its agent, so the push is allowed as NOT_AN_AGENT without
     * reading any pull request or run.
     */
    @Test
    void findPushAllowance_personsMachine_isAllowedAsNotAnAgentWithoutReadingPullRequests() {
        User person = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();

        assertThat(service.findPushAllowance(person, pushQuery(REPOSITORY, BRANCH, SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(true, 0, MAX_PUSHES, AgentPushAllowanceReason.NOT_AN_AGENT));
        verifyNoInteractions(agentPullRequestRepository, agentRunRepository);
    }

    /**
     * A refusal is logged at info level with the organization, the agent, the repository, the branch and the
     * reason, and nothing is logged at debug level for it.
     */
    @Test
    void findPushAllowance_refusal_isLoggedAtInfoWithWhoWhereAndWhy() {
        User agent = agentIn(organizationId);
        branchHas();

        service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID));

        verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.SERVICE),
                eq(AgentRunQueryServiceLogConstant.PUSH_REFUSED), eq(organizationId), eq(agent.getId()),
                eq(REPOSITORY), eq(BRANCH), eq(AgentPushAllowanceReason.NOT_OWN_BRANCH));
        verify(loggingService, never()).debug(any(LogPrefix.class), any(LogLayer.class), anyString(), any(Object[].class));
    }

    /**
     * An allowance is logged at debug level only, with the organization, the agent, the repository, the
     * branch and the reason.
     */
    @Test
    void findPushAllowance_allowance_isLoggedAtDebugOnly() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 0));
        when(githubApprovalsClient.isConfigured()).thenReturn(true);
        when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

        service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, SESSION_ID));

        verify(loggingService).debug(any(LogPrefix.class), eq(LogLayer.SERVICE),
                eq(AgentRunQueryServiceLogConstant.PUSH_ALLOWED), eq(organizationId), eq(agent.getId()),
                eq(REPOSITORY), eq(BRANCH), eq(AgentPushAllowanceReason.OWN_PULL_REQUEST));
        verify(loggingService, never()).info(any(LogPrefix.class), any(LogLayer.class), anyString(), any(Object[].class));
    }

    /**
     * A plan run's session of the agent pushing to the head of the agent's own open pull request, which its
     * build run opened from another session, is refused as NOT_THE_RUN_SESSION with no pushes reported.
     */
    @Test
    void findPushAllowance_planSessionOnTheOwnPullRequest_refusesItAsNotTheRunSession() {
        // Arrange: the agent's pull request was opened by its build run from SESSION_ID.
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 1));

        // Act and assert: the plan run's session is refused.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, PLAN_SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_THE_RUN_SESSION));
    }

    /**
     * A plan run's session of the agent pushing to the branch of the agent's running build run, before its pull
     * request is open, is refused as NOT_THE_RUN_SESSION: an agent may hold both runs at once.
     */
    @Test
    void findPushAllowance_planSessionOnTheBranchOfARunningBuildRun_refusesItAsNotTheRunSession() {
        // Arrange: a build run from SESSION_ID and a plan run of another ticket from PLAN_SESSION_ID both run.
        User agent = agentIn(organizationId);
        branchHas();
        AgentRun buildRun = runningRunOf(agent, AgentRunKind.BUILD);
        AgentRun planRun = AgentPullRequestMocks.run(organizationId, UUID.randomUUID(), agent.getId(),
                AgentRunKind.PLAN, AgentRunState.RUNNING);
        planRun.setSessionId(PLAN_SESSION_ID);
        when(agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndState(organizationId, agent.getId(),
                AgentRunState.RUNNING)).thenReturn(List.of(planRun, buildRun));
        planIsFor(REPOSITORY);
        ticketHasKey("OPS-12");

        // Act and assert: the plan run's session is refused on the build run's branch.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, PLAN_SESSION_ID)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_THE_RUN_SESSION));
    }

    /** A later build run of the ticket may push, from its own session, to the pull request an earlier one opened. */
    @Test
    void findPushAllowance_laterBuildRunSessionOnTheOwnPullRequest_allowsItAsOwnPullRequest() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 1));
        runningRunOf(agent, AgentRunKind.BUILD).setSessionId(NEXT_BUILD_SESSION_ID);
        planIsFor(REPOSITORY);
        ticketHasKey("OPS-12");
        when(githubApprovalsClient.isConfigured()).thenReturn(true);
        when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, NEXT_BUILD_SESSION_ID))).isEqualTo(
                new AgentPushAllowanceResponse(true, 1, MAX_PUSHES, AgentPushAllowanceReason.OWN_PULL_REQUEST));
    }

    /** A running plan run of the same ticket never owns the branch, so its session is refused on the pull request. */
    @Test
    void findPushAllowance_runningPlanRunSessionOnTheOwnPullRequest_refusesItAsNotTheRunSession() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 1));
        runningRunOf(agent, AgentRunKind.PLAN).setSessionId(PLAN_SESSION_ID);

        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, PLAN_SESSION_ID))).isEqualTo(
                new AgentPushAllowanceResponse(false, 0, MAX_PUSHES, AgentPushAllowanceReason.NOT_THE_RUN_SESSION));
        verifyNoInteractions(agentPlanVersionRepository, agentTicketReader);
    }

    /**
     * A request without a session id, as an older oba sends, is decided as before while the session id is not
     * required: the running build run's branch is allowed as OWN_RUN, and a warning names the agent and branch.
     */
    @Test
    void findPushAllowance_noSessionIdWhileNotRequired_allowsItAsBeforeAndWarns() {
        // Arrange: the default setting, which does not require the session id.
        User agent = agentIn(organizationId);
        branchHas();
        runningRunOf(agent, AgentRunKind.BUILD);
        planIsFor(REPOSITORY);
        ticketHasKey("OPS-12");

        // Act and assert: allowed, with the warning that times the switch.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, null)))
                .isEqualTo(new AgentPushAllowanceResponse(true, 0, MAX_PUSHES, AgentPushAllowanceReason.OWN_RUN));
        verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.VALIDATOR),
                eq(AgentRunExceptionLogConstant.PUSH_WITHOUT_SESSION_ID), eq(organizationId), eq(agent.getId()),
                eq(REPOSITORY), eq(BRANCH), eq(false));
    }

    /**
     * Once the session id is required, a request without one is refused as NOT_THE_RUN_SESSION, also on the
     * head of the agent's own open pull request.
     */
    @Test
    void findPushAllowance_noSessionIdWhileRequired_refusesItAsNotTheRunSession() {
        // Arrange: the setting is on, and the agent's own pull request has pushes left.
        agentRunProperties.setRequireRunSession(true);
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), 0));

        // Act and assert: refused.
        assertThat(service.findPushAllowance(agent, pushQuery(REPOSITORY, BRANCH, null)))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES,
                        AgentPushAllowanceReason.NOT_THE_RUN_SESSION));
    }

    @Nested
    @DisplayName("Listing the tickets on which an agent's work waits for people")
    class ListWaitingTickets {

        private final UUID agentUserId = UUID.randomUUID();
        private final UUID planTicketId = UUID.randomUUID();
        private final UUID buildTicketId = UUID.randomUUID();
        private final UUID retryTicketId = UUID.randomUUID();

        /**
         * A plan that waits for a decision, a build that waits for another ticket and a failed run on a TODO ticket
         * are listed in that order, each with its agent, organization, live ticket and phase.
         */
        @Test
        @DisplayName("A waiting plan, a waiting build and a run to retry are listed in that order with their phases")
        void planBuildAndRetry_areListedInThatOrderWithTheirPhases() {
            // Arrange
            // One OPEN plan waits for a decision, one queued build waits, and one ticket's newest run failed.
            AgentTicketView planTicket = aLiveTicket(planTicketId, AgentTicketStage.IN_PROGRESS);
            AgentTicketView buildTicket = aLiveTicket(buildTicketId, AgentTicketStage.IN_PROGRESS);
            AgentTicketView retryTicket = aLiveTicket(retryTicketId, AgentTicketStage.TODO);
            when(agentPlanVersionRepository.findWaitingForDecision(PlanReviewState.OPEN, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(anOpenPlanVersionOn(planTicketId)));
            when(agentRunRepository.findAllByStateAndWaitingForTicketIdIsNotNull(AgentRunState.QUEUED))
                    .thenReturn(List.of(aWaitingBuildOn(buildTicketId)));
            when(agentRunRepository.findNewestRunOfEachTicketInStates(AgentRunConstant.FAILED_STATES_TO_RETRY))
                    .thenReturn(List.of(aFailedRunOn(retryTicketId)));
            when(agentTicketReader.findLive(organizationId, planTicketId)).thenReturn(Optional.of(planTicket));
            when(agentTicketReader.findLive(organizationId, buildTicketId)).thenReturn(Optional.of(buildTicket));
            when(agentTicketReader.findLive(organizationId, retryTicketId)).thenReturn(Optional.of(retryTicket));
            // The agent is still assigned to the ticket of its plan and to the ticket of its failed run.
            when(agentTicketReader.isAgentAssigned(organizationId, planTicketId, agentUserId)).thenReturn(true);
            when(agentTicketReader.isAgentAssigned(organizationId, retryTicketId, agentUserId)).thenReturn(true);

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: the plan first, then the build, then the run to retry, each with its phase.
            assertThat(waiting).containsExactly(
                    new AgentWaitingTicket(organizationId, agentUserId, planTicket, AgentWorkPhase.PLAN_WAITING),
                    new AgentWaitingTicket(organizationId, agentUserId, buildTicket, AgentWorkPhase.BUILD_WAITING),
                    new AgentWaitingTicket(organizationId, agentUserId, retryTicket, AgentWorkPhase.BACK_TO_TODO));
        }

        /**
         * A waiting plan or build whose ticket was deleted since, which the live ticket read no longer finds, is
         * not listed.
         */
        @Test
        @DisplayName("A deleted ticket is never listed")
        void deletedTickets_areLeftOut() {
            // Arrange: a plan and a build wait, but both tickets were deleted.
            when(agentPlanVersionRepository.findWaitingForDecision(PlanReviewState.OPEN, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(anOpenPlanVersionOn(planTicketId)));
            when(agentRunRepository.findAllByStateAndWaitingForTicketIdIsNotNull(AgentRunState.QUEUED))
                    .thenReturn(List.of(aWaitingBuildOn(buildTicketId)));
            when(agentTicketReader.findLive(organizationId, planTicketId)).thenReturn(Optional.empty());
            when(agentTicketReader.findLive(organizationId, buildTicketId)).thenReturn(Optional.empty());

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: no ticket is listed.
            assertThat(waiting).isEmpty();
        }

        /**
         * An OPEN plan on a ticket a person moved to DONE is not listed, because a decision on a DONE ticket queues
         * no run.
         */
        @Test
        @DisplayName("A plan whose ticket is DONE is not listed")
        void planOnDoneTicket_isLeftOut() {
            // Arrange
            // The plan on the ticket is still OPEN, but a person moved the ticket to DONE.
            when(agentPlanVersionRepository.findWaitingForDecision(PlanReviewState.OPEN, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(anOpenPlanVersionOn(planTicketId)));
            when(agentTicketReader.findLive(organizationId, planTicketId))
                    .thenReturn(Optional.of(aLiveTicket(planTicketId, AgentTicketStage.DONE)));

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: the plan is not listed.
            assertThat(waiting).isEmpty();
        }

        /**
         * An OPEN plan whose agent a person unassigned from the ticket is not listed, because a decision then
         * queues no run for that agent.
         */
        @Test
        @DisplayName("A plan whose agent is no longer assigned to the ticket is not listed")
        void planOfUnassignedAgent_isLeftOut() {
            // Arrange
            // The plan on the ticket is still OPEN and the ticket is in progress.
            when(agentPlanVersionRepository.findWaitingForDecision(PlanReviewState.OPEN, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(anOpenPlanVersionOn(planTicketId)));
            when(agentTicketReader.findLive(organizationId, planTicketId))
                    .thenReturn(Optional.of(aLiveTicket(planTicketId, AgentTicketStage.IN_PROGRESS)));
            // A person unassigned the agent from the ticket.
            when(agentTicketReader.isAgentAssigned(organizationId, planTicketId, agentUserId)).thenReturn(false);

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: the plan is not listed.
            assertThat(waiting).isEmpty();
        }

        /**
         * A failed run whose ticket a person already moved out of TODO is not listed: the ticket was taken over.
         */
        @Test
        @DisplayName("A failed run whose ticket left TODO is not listed")
        void failedRunOnTicketNoLongerInTodo_isLeftOut() {
            // Arrange: the newest run failed, and a person moved the ticket on to IN_PROGRESS.
            when(agentRunRepository.findNewestRunOfEachTicketInStates(AgentRunConstant.FAILED_STATES_TO_RETRY))
                    .thenReturn(List.of(aFailedRunOn(retryTicketId)));
            when(agentTicketReader.findLive(organizationId, retryTicketId))
                    .thenReturn(Optional.of(aLiveTicket(retryTicketId, AgentTicketStage.IN_PROGRESS)));

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: the run is not listed.
            assertThat(waiting).isEmpty();
        }

        /**
         * A failed run on a TODO ticket whose agent a person unassigned from the ticket is not listed, because that
         * agent gets no retry there and its owner would be reminded every workday for nothing.
         */
        @Test
        @DisplayName("A failed run whose agent is no longer assigned to the ticket is not listed")
        void failedRunOfUnassignedAgent_isLeftOut() {
            // Arrange
            // The newest run failed and the ticket is back in TODO.
            when(agentRunRepository.findNewestRunOfEachTicketInStates(AgentRunConstant.FAILED_STATES_TO_RETRY))
                    .thenReturn(List.of(aFailedRunOn(retryTicketId)));
            when(agentTicketReader.findLive(organizationId, retryTicketId))
                    .thenReturn(Optional.of(aLiveTicket(retryTicketId, AgentTicketStage.TODO)));
            // A person unassigned the agent from the ticket.
            when(agentTicketReader.isAgentAssigned(organizationId, retryTicketId, agentUserId)).thenReturn(false);

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: the run is not listed.
            assertThat(waiting).isEmpty();
        }

        /**
         * A ticket whose plan waits for a decision and whose newest run also failed is listed once, as a plan that
         * waits, and its ticket is read once.
         */
        @Test
        @DisplayName("A ticket with a plan waiting is not listed again as a run to retry")
        void planWaitingAndFailedRunOnOneTicket_isListedOnceAsThePlan() {
            // Arrange
            // The plan on the ticket waits, the agent is still assigned, and the ticket's newest run failed.
            AgentTicketView planTicket = aLiveTicket(planTicketId, AgentTicketStage.TODO);
            when(agentPlanVersionRepository.findWaitingForDecision(PlanReviewState.OPEN, AgentRunConstant.OPEN_STATES))
                    .thenReturn(List.of(anOpenPlanVersionOn(planTicketId)));
            when(agentRunRepository.findNewestRunOfEachTicketInStates(AgentRunConstant.FAILED_STATES_TO_RETRY))
                    .thenReturn(List.of(aFailedRunOn(planTicketId)));
            when(agentTicketReader.findLive(organizationId, planTicketId)).thenReturn(Optional.of(planTicket));
            when(agentTicketReader.isAgentAssigned(organizationId, planTicketId, agentUserId)).thenReturn(true);

            // Act: the morning reminder reads the waiting tickets.
            List<AgentWaitingTicket> waiting = service.listWaitingTickets();

            // Assert: one item, the waiting plan, from one read of the ticket.
            assertThat(waiting).containsExactly(
                    new AgentWaitingTicket(organizationId, agentUserId, planTicket, AgentWorkPhase.PLAN_WAITING));
            verify(agentTicketReader, times(1)).findLive(organizationId, planTicketId);
        }

        /** The latest version of an OPEN plan of the agent on the ticket, with no open run on the ticket. */
        private AgentPlanVersion anOpenPlanVersionOn(UUID waitingTicketId) {
            return AgentPlanVersion.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .ticketId(waitingTicketId).agentUserId(agentUserId).build();
        }

        /** A queued build of the agent on the ticket that waits for another ticket's build. */
        private AgentRun aWaitingBuildOn(UUID waitingTicketId) {
            return AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(waitingTicketId)
                    .agentUserId(agentUserId).kind(AgentRunKind.BUILD).state(AgentRunState.QUEUED)
                    .waitingForTicketId(UUID.randomUUID()).build();
        }

        /** The agent's newest run on the ticket, which failed. */
        private AgentRun aFailedRunOn(UUID failedTicketId) {
            return AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(failedTicketId)
                    .agentUserId(agentUserId).kind(AgentRunKind.PLAN).state(AgentRunState.FAILED).build();
        }

        /** A live ticket of the organization in the stage. */
        private AgentTicketView aLiveTicket(UUID id, AgentTicketStage stage) {
            return new AgentTicketView(id, "KZN-" + id.toString().substring(0, 4), TITLE, DESCRIPTION, stage, false,
                    UUID.randomUUID(), organizationId, false);
        }
    }
}
