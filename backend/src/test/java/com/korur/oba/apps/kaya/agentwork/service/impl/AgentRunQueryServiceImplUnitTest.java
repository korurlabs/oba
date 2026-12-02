package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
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
    private static final int MAX_PUSHES = 3;

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private AgentRunMapper agentRunMapper;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;

    private final AgentPullRequestProperties agentPullRequestProperties = new AgentPullRequestProperties();

    private AgentRunQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentRunQueryServiceImpl(agentRunRepository, agentTicketQueryService,
                agentPlanVersionRepository, agentPlanReader, agentRunMapper,
                userQueryService, new AgentRunValidator(loggingService), agentRunSessionLinker,
                agentPullRequestRepository, agentPullRequestProperties);
        agentPullRequestProperties.setMaxFixRuns(MAX_PUSHES);
    }

    private void planMadeFrom(String title, String description) {
        AgentPlanVersion plan = AgentPlanVersion.builder()
                .id(planId)
                .organizationId(organizationId)
                .ticketId(ticketId)
                .ticketSha256(AgentRunTicketText.sha256(title, description))
                .build();
        when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(plan));
    }

    private void ticketReads(String title, String description) {
        when(agentTicketQueryService.findLive(ticketId))
                .thenReturn(Optional.of(AgentTicket.builder().id(ticketId).title(title).description(description).build()));
    }

    /**
     * A ticket whose title and description still match the digest the plan was made from counts as unchanged since the
     * plan.
     */
    @Test
    void isTicketChangedSincePlan_ticketUnchanged_returnsFalse() {
        planMadeFrom(TITLE, DESCRIPTION);
        ticketReads(TITLE, DESCRIPTION);

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isFalse();
    }

    /**
     * A ticket whose description was extended after the plan no longer matches the plan's digest and counts as changed,
     * so the approver sees that the plan was made from older text.
     */
    @Test
    void isTicketChangedSincePlan_descriptionEditedAfterThePlan_returnsTrue() {
        planMadeFrom(TITLE, DESCRIPTION);
        ticketReads(TITLE, DESCRIPTION + " Also Excel.");

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isTrue();
    }

    /**
     * A ticket that is no longer live counts as changed since the plan.
     */
    @Test
    void isTicketChangedSincePlan_ticketDeleted_returnsTrue() {
        planMadeFrom(TITLE, DESCRIPTION);
        when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.empty());

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isTrue();
    }

    /**
     * A plan version stored for another organization is unknown to the caller's organization: the check throws a not
     * found exception.
     */
    @Test
    void isTicketChangedSincePlan_planOfAnotherOrganization_throws404() {
        when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(AgentPlanVersion.builder()
                .id(planId).organizationId(UUID.randomUUID()).ticketId(ticketId).build()));

        assertThatThrownBy(() -> service.isTicketChangedSincePlan(organizationId, planId))
                .isInstanceOf(NotFoundException.class);
    }

    // A caller that loaded the run earlier in its transaction must see an end committed since.
    /**
     * A run loaded as RUNNING whose stored state is now CANCELLED reports CANCELLED, the stored state rather than the
     * loaded one.
     */
    @Test
    void getStoredState_runEndedSinceItWasLoaded_returnsTheStoredState() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .state(AgentRunState.RUNNING).build();
        when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.CANCELLED));

        assertThat(service.getStoredState(run)).isEqualTo(AgentRunState.CANCELLED);
    }

    /**
     * A run whose stored row is gone throws a not found exception with code KAY_AGW_012.
     */
    @Test
    void getStoredState_runGone_throwsNotFound() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .state(AgentRunState.RUNNING).build();
        when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getStoredState(run))
                .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
    }

    // The next run is read among the caller's own runs, so the caller is the run's agent and is not looked up.
    /**
     * The oldest queued run of the calling agent that waits for no other ticket is mapped with the caller's first name
     * as the agent name, and no user is looked up.
     */
    @Test
    void findNext_queuedRun_mapsItWithTheCallersName() {
        UUID agentId = UUID.randomUUID();
        User agent = User.builder().id(agentId).kind(UserKind.AGENT)
                .profile(UserProfile.builder().firstName("Builder").build())
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(ticketId)
                .agentUserId(agentId).kind(AgentRunKind.PLAN).state(AgentRunState.QUEUED).build();
        when(agentRunRepository
                .findFirstByOrganizationIdAndAgentUserIdAndStateAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
                        organizationId, agentId, AgentRunState.QUEUED))
                .thenReturn(Optional.of(run));
        AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, "Builder", AgentRunKind.PLAN,
                AgentRunState.QUEUED, null, null, null, false, null, null, null, null, null, null, null);
        when(agentRunMapper.toResponse(run, "Builder", null)).thenReturn(response);

        assertThat(service.findNext(agent)).contains(response);
        verifyNoInteractions(userQueryService);
    }

    // ---------- push allowance ----------

    /** An agent of the organization. */
    private static User agentIn(UUID agentOrganizationId) {
        return User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(agentOrganizationId).build()).build();
    }

    /**
     * An open pull request on the branch, opened by a build run of the agent that Kaya can still find, which
     * used the given number of pushes.
     */
    private AgentPullRequest openPullRequestOf(UUID agentUserId, int pushesUsed) {
        AgentRun run = AgentPullRequestMocks.run(organizationId, ticketId, agentUserId, AgentRunKind.BUILD,
                AgentRunState.SUCCEEDED);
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
     * A branch without an open agent pull request, as a build run's branch is until its finish links the
     * pull request, is allowed with no pushes used, and no run is looked up.
     */
    @Test
    void findPushAllowance_noOpenPullRequestOnTheBranch_allowsThePush() {
        branchHas();

        assertThat(service.findPushAllowance(agentIn(organizationId), REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(true, 0, MAX_PUSHES));
        verifyNoInteractions(agentRunRepository);
    }

    /**
     * The caller's own open pull request with pushes left allows the push and reports how many it used and
     * the most it may get.
     */
    @Test
    void findPushAllowance_ownPullRequestWithPushesLeft_allowsItAndReportsThePushesUsed() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), MAX_PUSHES - 1));

        assertThat(service.findPushAllowance(agent, REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(true, MAX_PUSHES - 1, MAX_PUSHES));
    }

    /**
     * The caller's own open pull request that used every push refuses the push with the count at the
     * maximum, which the session's hook reports as no pushes left.
     */
    @Test
    void findPushAllowance_ownPullRequestThatUsedEveryPush_refusesItWithTheCountAtTheMaximum() {
        User agent = agentIn(organizationId);
        branchHas(openPullRequestOf(agent.getId(), MAX_PUSHES));

        assertThat(service.findPushAllowance(agent, REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(false, MAX_PUSHES, MAX_PUSHES));
    }

    /**
     * An open pull request whose run belongs to another agent of the organization refuses the push with a
     * count of 0, even when that agent used every push, so the hook reports another agent's pull request
     * and the caller does not learn the other agent's count.
     */
    @Test
    void findPushAllowance_anotherAgentsPullRequest_refusesItWithoutTheOtherAgentsCount() {
        branchHas(openPullRequestOf(UUID.randomUUID(), MAX_PUSHES));

        assertThat(service.findPushAllowance(agentIn(organizationId), REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES));
    }

    /**
     * An open pull request whose run Kaya can no longer find names no agent, so it counts as another
     * agent's and the push is refused.
     */
    @Test
    void findPushAllowance_runOfThePullRequestGone_refusesItAsAnotherAgents() {
        UUID goneRunId = UUID.randomUUID();
        when(agentRunRepository.findById(goneRunId)).thenReturn(Optional.empty());
        branchHas(AgentPullRequestMocks.openPullRequest(organizationId, ticketId, goneRunId));

        assertThat(service.findPushAllowance(agentIn(organizationId), REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(false, 0, MAX_PUSHES));
    }

    /**
     * An agent of another organization reads open pull requests in its own organization only, so a pull
     * request of this organization on the same repository and branch neither refuses its push nor shows.
     */
    @Test
    void findPushAllowance_agentOfAnotherOrganization_readsOnlyItsOwnOrganization() {
        UUID otherOrganizationId = UUID.randomUUID();

        assertThat(service.findPushAllowance(agentIn(otherOrganizationId), REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(true, 0, MAX_PUSHES));
        verify(agentPullRequestRepository).findAllOpenByHead(otherOrganizationId, REPOSITORY, BRANCH,
                AgentPullRequestState.OPEN);
        verify(agentPullRequestRepository, never()).findAllOpenByHead(organizationId, REPOSITORY, BRANCH,
                AgentPullRequestState.OPEN);
    }

    /**
     * A caller that is not an agent has no agent organization; only agents are capped and a person takes a
     * pull request over after its agent, so the push is allowed without reading any pull request.
     */
    @Test
    void findPushAllowance_personsMachine_isAllowedWithoutReadingPullRequests() {
        User person = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();

        assertThat(service.findPushAllowance(person, REPOSITORY, BRANCH))
                .isEqualTo(new AgentPushAllowanceResponse(true, 0, MAX_PUSHES));
        verifyNoInteractions(agentPullRequestRepository, agentRunRepository);
    }
}
