package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapperImpl;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.dojo.dto.SortResolver;

@ExtendWith(MockitoExtension.class)
class AgentWorkQueryServiceImplUnitTest {

    private static final Instant AT = AgentPullRequestMocks.AT;
    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentRunValidator agentRunValidator;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;
    @Mock
    private RunAgentReader runAgentReader;
    @Mock
    private SessionQueryService sessionQueryService;

    private AgentWorkQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID callerId = UUID.randomUUID();
    private final User caller = User.builder().id(callerId).kind(UserKind.HUMAN).build();

    @BeforeEach
    void setUp() {
        service = new AgentWorkQueryServiceImpl(agentRunRepository, agentPlanReader, agentPullRequestRepository,
                new AgentPullRequestProperties(), agentRunQueryService, new AgentRunMapperImpl(), agentTicketReader,
                agentRunValidator, userAccessHelper, organizationMemberQueryService, userQueryService, loggingService,
                agentRunSessionLinker, runAgentReader, sessionQueryService, new SortResolver(new LoggingService()));
        // Every session is readable unless a test narrows the reader.
        lenient().when(sessionQueryService.getReader(any(), eq(organizationId)))
                .thenReturn(new SessionReaderInternal(true, Set.of(callerId)));
        lenient().when(agentTicketReader.findLiveOnBoard(organizationId, boardId, ticketId))
                .thenReturn(Optional.of(ticket()));
        // The validator hands back the live ticket of the board, whose key the page shows.
        lenient().when(agentRunValidator.ensureTicketOnBoard(any(), eq(boardId), eq(ticketId))).thenReturn(ticket());
    }

    /** Another ticket of the organization, which a queued build may be held for. */
    private AgentTicketView anotherTicket(UUID otherTicketId) {
        return new AgentTicketView(otherTicketId, "KZN-312", "Other title", null, AgentTicketStage.IN_PROGRESS, false,
                boardId, organizationId, false);
    }

    /** A QUEUED build of the ticket, held for another ticket that changes the same files. */
    private AgentRun aBuildHeldFor(UUID otherTicketId) {
        AgentRun run = run(AgentRunKind.BUILD, AgentRunState.QUEUED, AT);
        run.setWaitingForTicketId(otherTicketId);
        return run;
    }

    private AgentTicketView ticket() {
        return new AgentTicketView(ticketId, "KZN-311", "Title", null, AgentTicketStage.IN_PROGRESS, false, boardId,
                organizationId, false);
    }

    private AgentRun run(AgentRunKind kind, AgentRunState state, Instant createdAt) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentId)
                .kind(kind)
                .state(state)
                .createdAt(createdAt)
                .build();
    }

    private AgentPlanVersionView plan(AgentRun planRun, int versionNumber, PlanReviewState reviewState) {
        return decided(planRun, versionNumber, reviewState, null, null, null);
    }

    private AgentPlanVersionView decided(AgentRun planRun, int versionNumber, PlanReviewState reviewState,
                                         UUID deciderId, Instant decidedAt, String comment) {
        AgentPlanVersion row = AgentPlanVersion.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentId)
                .runId(planRun.getId())
                .planId(UUID.randomUUID())
                .planVersionId(UUID.randomUUID())
                .versionNumber(versionNumber)
                .repositoryFullName(AgentPullRequestMocks.REPOSITORY)
                .fileScope(new String[] {"backend/src/main/java/com/example/"})
                .createdAt(planRun.getCreatedAt())
                .build();
        PlanFeedbackResponse decision = deciderId == null ? null
                : new PlanFeedbackResponse(UUID.randomUUID(), versionNumber,
                        new PlanReferenceResponse(deciderId, "Ada Lovelace"), PlanFeedbackDecision.REQUEST_CHANGES,
                        comment, null, null, null, decidedAt, null, null);
        return new AgentPlanVersionView(row, "1. Add the export.", "a".repeat(64), reviewState, decision,
                decision == null ? List.of() : List.of(decision));
    }

    private AgentPullRequest openPullRequest() {
        AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(organizationId, ticketId,
                UUID.randomUUID());
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.of(pullRequest));
        return pullRequest;
    }

    private void callerHasRole(OrganizationMemberRole role) {
        OrganizationMember member = mock(OrganizationMember.class);
        when(member.getRole()).thenReturn(role);
        when(organizationMemberQueryService.findMember(organizationId, callerId)).thenReturn(Optional.of(member));
    }

    /**
     * The ticket's runs and plan versions come newest first; each plan shows who decided it and the ticket
     * text its plan run served, and a ticket without a pull request shows none.
     */
    @Test
    void getAgentWork_runsAndPlans_mappedNewestFirstWithDeciderAndServedText() {
        AgentRun firstPlanRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, AT.minusSeconds(7200));
        AgentRun secondPlanRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, AT.minusSeconds(3600));
        secondPlanRun.setServedTitle(TITLE);
        secondPlanRun.setServedDescription(DESCRIPTION);
        UUID deciderId = UUID.randomUUID();
        AgentPlanVersionView rejected = decided(firstPlanRun, 1, null, deciderId,
                AT.minusSeconds(5400), "Keep the old lookup.");
        AgentPlanVersionView proposed = plan(secondPlanRun, 2, PlanReviewState.OPEN);
        User decider = User.builder().id(deciderId).kind(UserKind.HUMAN)
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
        when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId))
                .thenReturn(List.of(secondPlanRun, firstPlanRun));
        when(agentPlanReader.listOfTicket(ticketId)).thenReturn(List.of(rejected, proposed));
        when(userQueryService.getUserEntitiesByIds(List.of(deciderId))).thenReturn(List.of(decider));
        when(agentRunQueryService.isTicketChangedSincePlan(organizationId, proposed.row().getId())).thenReturn(true);
        when(agentRunQueryService.isTicketChangedSincePlan(organizationId, rejected.row().getId())).thenReturn(false);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        verify(userAccessHelper).requireAdminOrAgentOwner(caller, organizationId,
                Set.of(agentId));
        assertThat(response.runs()).extracting(AgentRunResponse::id)
                .containsExactly(secondPlanRun.getId(), firstPlanRun.getId());
        assertThat(response.plans()).extracting(AgentPlanResponse::versionNumber).containsExactly(2, 1);
        AgentPlanResponse newest = response.plans().get(0);
        assertThat(newest.ticketChanged()).isTrue();
        assertThat(newest.servedTitle()).isEqualTo(TITLE);
        assertThat(newest.servedDescription()).isEqualTo(DESCRIPTION);
        assertThat(newest.reviewState()).isEqualTo(PlanReviewState.OPEN);
        assertThat(newest.decidedByFirstName()).isNull();
        assertThat(newest.fileScope()).containsExactly("backend/src/main/java/com/example/");
        AgentPlanResponse oldest = response.plans().get(1);
        assertThat(oldest.ticketChanged()).isFalse();
        assertThat(oldest.reviewState()).isNull();
        assertThat(oldest.decidedAt()).isEqualTo(AT.minusSeconds(5400));
        assertThat(oldest.decidedByFirstName()).isEqualTo("Ada");
        assertThat(oldest.decidedByLastName()).isEqualTo("Lovelace");
        assertThat(oldest.decisionComment()).isEqualTo("Keep the old lookup.");
        assertThat(oldest.sha256()).isEqualTo("a".repeat(64));
        assertThat(response.pullRequest()).isNull();
    }

    /**
     * A plan version whose plan run is not among the ticket's runs is still shown, without a served title or
     * description, and no user is read.
     */
    @Test
    void getAgentWork_planRunGone_servedTextIsNull() {
        AgentRun goneRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, AT);
        AgentPlanVersionView proposed = plan(goneRun, 1, PlanReviewState.OPEN);
        when(agentPlanReader.listOfTicket(ticketId)).thenReturn(List.of(proposed));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.runs()).isEmpty();
        assertThat(response.plans()).singleElement().satisfies((AgentPlanResponse shown) -> {
            assertThat(shown.servedTitle()).isNull();
            assertThat(shown.servedDescription()).isNull();
        });
        verifyNoInteractions(userQueryService);
    }

    /**
     * Without an open pull request the newest one is shown, so a merged pull request stays visible after
     * the work ended.
     */
    @Test
    void getAgentWork_noOpenPullRequest_showsTheNewest() {
        AgentPullRequest merged = AgentPullRequestMocks.openPullRequest(organizationId, ticketId, UUID.randomUUID());
        merged.setState(AgentPullRequestState.MERGED);
        when(agentPullRequestRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                .thenReturn(Optional.of(merged));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.pullRequest().state()).isEqualTo(AgentPullRequestState.MERGED);
        assertThat(response.pullRequest().number()).isEqualTo(7);
    }

    /**
     * A pull request row of another organization on the same ticket id is never shown, so one
     * organization's work does not leak into another's.
     */
    @Test
    void getAgentWork_pullRequestOfAnotherOrganization_isNotShown() {
        AgentPullRequest foreign = AgentPullRequestMocks.openPullRequest(UUID.randomUUID(), ticketId,
                UUID.randomUUID());
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.of(foreign));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.pullRequest()).isNull();
    }

    /**
     * An open pull request is shown with its repository, number, link, head and the CI verdict of that
     * head, which tells the reader whether the agent's checks pass.
     */
    @Test
    void getAgentWork_openPullRequest_showsItsHeadAndCiVerdict() {
        AgentPullRequest pullRequest = openPullRequest();
        pullRequest.setCiState(AgentPullRequestCiState.RED);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        AgentPullRequestResponse shown = response.pullRequest();
        assertThat(shown.repositoryFullName()).isEqualTo(AgentPullRequestMocks.REPOSITORY);
        assertThat(shown.number()).isEqualTo(7);
        assertThat(shown.url()).isEqualTo("https://github.com/" + AgentPullRequestMocks.REPOSITORY + "/pull/7");
        assertThat(shown.headBranch()).isEqualTo(AgentPullRequestMocks.HEAD_BRANCH);
        assertThat(shown.headSha()).isEqualTo(AgentPullRequestMocks.HEAD_SHA);
        assertThat(shown.state()).isEqualTo(AgentPullRequestState.OPEN);
        assertThat(shown.ciState()).isEqualTo(AgentPullRequestCiState.RED);
    }

    /**
     * An agent caller may not decide, and its membership is never read, since only a person approves a plan or requests
     * changes.
     */
    @Test
    void getAgentWork_agentCaller_cannotDecide() {
        User agent = User.builder().id(callerId).kind(UserKind.AGENT).build();

        AgentWorkResponse response = service.getAgentWork(agent, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isFalse();
        verifyNoInteractions(organizationMemberQueryService);
    }

    /**
     * A MEMBER of the organization may not decide, since deciding an agent's plan takes an ADMIN or OWNER.
     */
    @Test
    void getAgentWork_organizationMember_cannotDecide() {
        callerHasRole(OrganizationMemberRole.MEMBER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isFalse();
    }

    /**
     * An ADMIN of the organization may decide.
     */
    @Test
    void getAgentWork_organizationAdmin_canDecide() {
        callerHasRole(OrganizationMemberRole.ADMIN);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isTrue();
    }

    /**
     * An OWNER of the organization may decide.
     */
    @Test
    void getAgentWork_organizationOwner_canDecide() {
        callerHasRole(OrganizationMemberRole.OWNER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isTrue();
    }

    /** An agent of the organization with the name and owner, as the organization's agent lookup finds it. */
    private UUID agentOwnedBy(String name, UUID ownerUserId) {
        UUID id = UUID.randomUUID();
        User agent = User.builder().id(id).kind(UserKind.AGENT)
                .profile(UserProfile.builder().firstName(name).build())
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).ownerUserId(ownerUserId)
                        .build())
                .build();
        lenient().when(userQueryService.findAgent(organizationId, id)).thenReturn(Optional.of(agent));
        return id;
    }

    /**
     * An ADMIN may start every agent assigned to the ticket, the one they own and the one another person owns, ordered
     * by name ignoring case.
     */
    @Test
    void getAgentWork_organizationAdmin_mayStartEveryAssignedAgentOrderedByName() {
        UUID ownAgentId = agentOwnedBy("reviewer", callerId);
        UUID otherAgentId = agentOwnedBy("Builder", UUID.randomUUID());
        when(agentTicketReader.findAssignedAgentIds(organizationId, ticketId)).thenReturn(List.of(ownAgentId, otherAgentId));
        callerHasRole(OrganizationMemberRole.ADMIN);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).containsExactly(new AgentRef(otherAgentId, "Builder"),
                new AgentRef(ownAgentId, "reviewer"));
    }

    /**
     * A MEMBER may start only the assigned agent they own; the assigned agent of another owner is left out.
     */
    @Test
    void getAgentWork_organizationMember_mayStartOnlyTheAssignedAgentsTheyOwn() {
        UUID ownAgentId = agentOwnedBy("Builder", callerId);
        UUID otherAgentId = agentOwnedBy("Reviewer", UUID.randomUUID());
        when(agentTicketReader.findAssignedAgentIds(organizationId, ticketId)).thenReturn(List.of(otherAgentId, ownAgentId));
        callerHasRole(OrganizationMemberRole.MEMBER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).containsExactly(new AgentRef(ownAgentId, "Builder"));
    }

    // Kaya shows the organization's agent list to an ADMIN or OWNER only, so each run names its own agent.
    /**
     * Each run carries its agent's name from one lookup for all the ticket's runs, a run whose agent the lookup does
     * not find carries none, and no name is read per run.
     */
    @Test
    void getAgentWork_runsOfSeveralAgents_carryEachAgentsNameReadInOneLookup() {
        AgentRun buildRun = run(AgentRunKind.BUILD, AgentRunState.SUCCEEDED, AT);
        AgentRun planRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, AT.minusSeconds(3600));
        AgentRun runOfDeletedAgent = run(AgentRunKind.PLAN, AgentRunState.CANCELLED, AT.minusSeconds(7200));
        runOfDeletedAgent.setAgentUserId(UUID.randomUUID());
        List<AgentRun> runs = List.of(buildRun, planRun, runOfDeletedAgent);
        when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(runs);
        when(runAgentReader.agentNamesOf(organizationId, runs)).thenReturn(Map.of(agentId, "Builder"));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.runs()).extracting(AgentRunResponse::agentName).containsExactly("Builder", "Builder", null);
        verify(runAgentReader, times(1)).agentNamesOf(organizationId, runs);
        verify(runAgentReader, never()).agentNameOf(any());
    }

    /**
     * An agent that has a run on the ticket but is not assigned to it is named in the access check and its run is
     * listed, yet it is not startable even for an OWNER, since a start needs an assigned agent.
     */
    @Test
    void getAgentWork_agentWithOnlyARunOnTheTicket_isNeverStartable() {
        UUID unassignedAgentId = agentOwnedBy("Builder", callerId);
        AgentRun run = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, AT);
        run.setAgentUserId(unassignedAgentId);
        when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
        callerHasRole(OrganizationMemberRole.OWNER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        verify(userAccessHelper).requireAdminOrAgentOwner(caller, organizationId, Set.of(unassignedAgentId));
        assertThat(response.runs()).extracting(AgentRunResponse::agentUserId).containsExactly(unassignedAgentId);
        assertThat(response.startableAgents()).isEmpty();
    }

    /**
     * An assigned id that the organization's agent lookup does not find is not startable, even for an ADMIN.
     */
    @Test
    void getAgentWork_assignedIdThatIsNoAgentOfTheOrganization_isNotStartable() {
        UUID unknownId = UUID.randomUUID();
        when(agentTicketReader.findAssignedAgentIds(organizationId, ticketId)).thenReturn(List.of(unknownId));
        when(userQueryService.findAgent(organizationId, unknownId)).thenReturn(Optional.empty());
        callerHasRole(OrganizationMemberRole.ADMIN);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).isEmpty();
    }

    /**
     * An agent caller may start no agent, not even an assigned agent it owns, and no agent is looked up, since only a
     * person starts a run.
     */
    @Test
    void getAgentWork_agentCaller_mayStartNoAgentEvenItsOwn() {
        User agentCaller = User.builder().id(callerId).kind(UserKind.AGENT).build();
        UUID assignedAgentId = agentOwnedBy("Builder", callerId);
        when(agentTicketReader.findAssignedAgentIds(organizationId, ticketId)).thenReturn(List.of(assignedAgentId));

        AgentWorkResponse response = service.getAgentWork(agentCaller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).isEmpty();
        verify(userQueryService, never()).findAgent(any(), any());
    }

    /**
     * A ticket that is not on the named board of the organization is refused with the validator's not found
     * error before any run, plan, pull request or access check is read.
     */
    @Test
    void getAgentWork_ticketNotOnTheBoard_throwsBeforeReadingAnything() {
        UUID otherBoardId = UUID.randomUUID();
        NotFoundException missing = new NotFoundException(ExceptionDomainKayaError.AGW_TICKET_NOT_FOUND, Map.of());
        when(agentTicketReader.findLiveOnBoard(organizationId, otherBoardId, ticketId))
                .thenReturn(Optional.empty());
        when(agentRunValidator.ensureTicketOnBoard(Optional.empty(), otherBoardId, ticketId)).thenThrow(missing);

        assertThatThrownBy(() -> service.getAgentWork(caller, organizationId, otherBoardId, ticketId))
                .isSameAs(missing);

        verifyNoInteractions(agentRunRepository, agentPlanReader, agentPullRequestRepository, userAccessHelper);
    }

    /**
     * A caller who is neither an ADMIN or OWNER nor the owner of an agent assigned to the ticket or with a run
     * on it is refused by the access check, which names both kinds of agent, before any plan or pull request
     * is read.
     */
    @Test
    void getAgentWork_callerNeitherAdminNorOwnerOfTheTicketsAgents_throwsBeforeReadingThePlans() {
        UUID assignedAgentId = UUID.randomUUID();
        AgentRun run = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, Instant.parse("2026-04-01T10:00:00Z"));
        when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
        when(agentTicketReader.findAssignedAgentIds(organizationId, ticketId)).thenReturn(List.of(assignedAgentId));
        ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
        doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(caller, organizationId,
                Set.of(assignedAgentId, run.getAgentUserId()));

        assertThatThrownBy(() -> service.getAgentWork(caller, organizationId, boardId, ticketId)).isSameAs(refused);

        verifyNoInteractions(agentPlanReader, agentPullRequestRepository);
    }

    // --- The runs list ---

    private void givenRunsPage(List<AgentRun> runs) {
        when(agentRunRepository.findAll(ArgumentMatchers.<Specification<AgentRun>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(runs));
    }

    /**
     * An ADMIN lists the runs without a read of owned agents or an ADMIN check, and the row carries the ticket key and
     * board, the linked Kaya session and whether it waits, and the URL of the pull request the run opened.
     */
    @Test
    void listRuns_adminOrOwner_listsEveryRunWithoutReadingOwnedAgents() {
        callerHasRole(OrganizationMemberRole.ADMIN);
        AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT);
        givenRunsPage(List.of(run));
        when(agentTicketReader.findAllByIds(organizationId, Set.of(ticketId))).thenReturn(Map.of(ticketId, ticket()));
        when(agentRunSessionLinker.sessionsOf(organizationId, List.of(run)))
                .thenReturn(Map.of(run.getId(), new AgentRunSession("sess-1", true)));
        AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(organizationId, ticketId, run.getId());
        when(agentPullRequestRepository.findAllByTicketIdIn(Set.of(ticketId))).thenReturn(List.of(pullRequest));

        Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

        assertThat(page.getContent()).singleElement().satisfies((AgentRunListResponse row) -> {
            assertThat(row.id()).isEqualTo(run.getId());
            assertThat(row.ticketKey()).isEqualTo("KZN-311");
            assertThat(row.boardId()).isEqualTo(boardId);
            assertThat(row.kayaSessionId()).isEqualTo("sess-1");
            assertThat(row.waiting()).isTrue();
            assertThat(row.pullRequestUrl()).isEqualTo(pullRequest.getUrl());
        });
        verify(userAccessHelper, never()).findOwnedAgentIds(any(), any());
        verify(userAccessHelper, never()).requireAdmin(any(), any());
    }

    /**
     * A MEMBER who owns an agent gets the list without the ADMIN check, and an empty page reads no pull requests.
     */
    @Test
    void listRuns_memberWhoOwnsAnAgent_listsWithoutTheAdminCheck() {
        callerHasRole(OrganizationMemberRole.MEMBER);
        when(userAccessHelper.findOwnedAgentIds(caller, organizationId)).thenReturn(Set.of(agentId));
        givenRunsPage(List.of());

        Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

        assertThat(page.getContent()).isEmpty();
        verify(userAccessHelper, never()).requireAdmin(any(), any());
        verifyNoInteractions(agentPullRequestRepository);
    }

    /**
     * A MEMBER who owns no agent is refused with the 403 of the ADMIN check before any run is read.
     */
    @Test
    void listRuns_memberWhoOwnsNoAgent_isRefusedBeforeTheList() {
        callerHasRole(OrganizationMemberRole.MEMBER);
        when(userAccessHelper.findOwnedAgentIds(caller, organizationId)).thenReturn(Set.of());
        doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE))
                .when(userAccessHelper).requireAdmin(caller, organizationId);

        assertThatThrownBy(() -> service.listRuns(caller, organizationId, new AgentRunQueryRequest()))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(agentRunRepository);
    }

    /**
     * The ticket's runs in Kaya: the ticket's key, why its queued run has not started yet, and how many pushes its
     * pull request used.
     */
    @Nested
    @DisplayName("Reading the agent work of a ticket")
    class GetAgentWork {

        /**
         * A queued build held for another ticket names that ticket by key, so a person sees what it waits on.
         */
        @Test
        @DisplayName("A queued build held for another ticket names that ticket by key")
        void heldBuild_namesTheOtherTicketByKey() {
            // Arrange: the ticket's only run is a queued build held for another ticket.
            UUID otherTicketId = UUID.randomUUID();
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId))
                    .thenReturn(List.of(aBuildHeldFor(otherTicketId)));
            when(agentTicketReader.findAllByIds(organizationId, Set.of(otherTicketId)))
                    .thenReturn(Map.of(otherTicketId, anotherTicket(otherTicketId)));

            // Act: the reader opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the queue names the other ticket by id and key.
            AgentRunQueueResponse queue = response.queue();
            assertThat(queue.waitingForTicketId()).isEqualTo(otherTicketId);
            assertThat(queue.waitingForTicketKey()).isEqualTo("KZN-312");
        }

        /**
         * A ticket without a queued run has no queue to explain.
         */
        @Test
        @DisplayName("A ticket without a queued run shows no queue")
        void noQueuedRun_showsNoQueue() {
            // Arrange: the ticket's only run has ended.
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId))
                    .thenReturn(List.of(run(AgentRunKind.BUILD, AgentRunState.SUCCEEDED, AT)));

            // Act: the reader opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: no queue is shown.
            assertThat(response.queue()).isNull();
        }

        /**
         * The page names the ticket by the key of the live ticket the validator handed back.
         */
        @Test
        @DisplayName("The ticket's runs name the ticket by its key")
        void anyTicket_isNamedByItsKey() {
            // Arrange: the ticket has no runs; its live view carries the key KZN-311.

            // Act: the reader opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the response carries the ticket's key.
            assertThat(response.ticketKey()).isEqualTo("KZN-311");
        }

        /**
         * The page heads the ticket's runs with the ticket's current title and status, from the live ticket view the
         * page already reads, so no second read of the ticket is made.
         */
        @Test
        @DisplayName("The ticket's runs show the ticket's current title and status")
        void anyTicket_showsItsTitleAndStatus() {
            // Arrange: the ticket has no runs; its live view carries the title "Title" and the stage IN_PROGRESS.

            // Act: the reader opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the response carries the title and the status, and the ticket was read once.
            assertThat(response.ticketTitle()).isEqualTo("Title");
            assertThat(response.ticketStatus()).isEqualTo(AgentTicketStage.IN_PROGRESS);
            verify(agentTicketReader).findLiveOnBoard(organizationId, boardId, ticketId);
        }

        /**
         * The failure detail is free text the agent's session wrote, so a member who may not read that agent's
         * sessions sees the run's reason code but not its detail.
         */
        @Test
        @DisplayName("A failed run of an agent the member does not own shows its reason but not its detail")
        void failedRunOfAgentTheMemberDoesNotOwn_hidesTheDetail() {
            // Arrange: one failed run with a reason and a detail; the reader reads only their own sessions.
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.FAILED, AT);
            run.setFailureReason("VERIFICATION_FAILED");
            run.setFailureDetail("mvn clean verify failed");
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
            when(sessionQueryService.getReader(caller, organizationId))
                    .thenReturn(new SessionReaderInternal(false, Set.of(callerId)));

            // Act: the member opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the reason is shown and the detail is not.
            AgentRunResponse row = response.runs().getFirst();
            assertThat(row.failureReason()).isEqualTo("VERIFICATION_FAILED");
            assertThat(row.failureDetail()).isNull();
        }

        /**
         * A member who owns the run's agent may read its sessions, so the failed run shows its detail as well.
         */
        @Test
        @DisplayName("A failed run of an agent the member owns shows its reason and its detail")
        void failedRunOfAgentTheMemberOwns_showsTheDetail() {
            // Arrange: the same failed run, and a reader whose readable users include the agent.
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.FAILED, AT);
            run.setFailureReason("VERIFICATION_FAILED");
            run.setFailureDetail("mvn clean verify failed");
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
            when(sessionQueryService.getReader(caller, organizationId))
                    .thenReturn(new SessionReaderInternal(false, Set.of(callerId, agentId)));

            // Act: the member opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: both the reason and the detail are shown.
            AgentRunResponse row = response.runs().getFirst();
            assertThat(row.failureReason()).isEqualTo("VERIFICATION_FAILED");
            assertThat(row.failureDetail()).isEqualTo("mvn clean verify failed");
        }

        /**
         * The pull request shows the pushes it got and the configured limit of ten, so a person sees how close the
         * agent is to handing the ticket back.
         */
        @Test
        @DisplayName("The pull request shows the pushes used and the limit of ten")
        void pullRequestWithPushes_showsThePushesUsedAndTheLimit() {
            // Arrange: the ticket's open pull request got three pushes since it was linked.
            AgentPullRequest pullRequest = openPullRequest();
            pullRequest.setFixRunsUsed(3);

            // Act: the reader opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the pull request shows three pushes used of ten.
            assertThat(response.pullRequest().fixRunsUsed()).isEqualTo(3);
            assertThat(response.pullRequest().maxFixRuns()).isEqualTo(10);
        }

        /**
         * A run's session link, waiting state and URL open the agent's session, so the page of a ticket shows them
         * only for an agent whose sessions the reader may read.
         */
        @Test
        @DisplayName("A run of an agent the member does not own shows no session, no waiting state and no URL")
        void runOfAgentTheMemberDoesNotOwn_hidesTheSession() {
            // Arrange: one running run with a linked, waiting session; the reader reads only their own sessions.
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT);
            run.setSessionUrl("https://claude.ai/code/session_1");
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
            when(agentRunSessionLinker.sessionsOf(organizationId, List.of(run)))
                    .thenReturn(Map.of(run.getId(), new AgentRunSession("sess-1", true)));
            when(sessionQueryService.getReader(caller, organizationId))
                    .thenReturn(new SessionReaderInternal(false, Set.of(callerId)));

            // Act: the member opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the run is listed without any part of the session.
            assertThat(response.runs()).singleElement().satisfies((AgentRunResponse row) -> {
                assertThat(row.id()).isEqualTo(run.getId());
                assertThat(row.kayaSessionId()).isNull();
                assertThat(row.sessionUrl()).isNull();
                assertThat(row.waiting()).isFalse();
            });
        }

        @Test
        @DisplayName("A run of an agent the member owns shows its session, waiting state and URL")
        void runOfAgentTheMemberOwns_showsTheSession() {
            // Arrange: the same run, and a reader whose readable users include the agent.
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT);
            run.setSessionUrl("https://claude.ai/code/session_1");
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
            when(agentRunSessionLinker.sessionsOf(organizationId, List.of(run)))
                    .thenReturn(Map.of(run.getId(), new AgentRunSession("sess-1", true)));
            when(sessionQueryService.getReader(caller, organizationId))
                    .thenReturn(new SessionReaderInternal(false, Set.of(callerId, agentId)));

            // Act: the member opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the run carries its session.
            assertThat(response.runs()).singleElement().satisfies((AgentRunResponse row) -> {
                assertThat(row.kayaSessionId()).isEqualTo("sess-1");
                assertThat(row.sessionUrl()).isEqualTo("https://claude.ai/code/session_1");
                assertThat(row.waiting()).isTrue();
            });
        }

        @Test
        @DisplayName("A member sees the session only of the runs of agents they own")
        void runsOfTwoAgents_memberSeesOnlyTheOwnedAgentsSession() {
            // Arrange: two runs of two agents, both with a session; the member owns only the first agent.
            UUID otherAgentId = UUID.randomUUID();
            AgentRun owned = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT);
            owned.setSessionUrl("https://claude.ai/code/owned");
            AgentRun foreign = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT.minusSeconds(60));
            foreign.setAgentUserId(otherAgentId);
            foreign.setSessionUrl("https://claude.ai/code/foreign");
            List<AgentRun> runs = List.of(owned, foreign);
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(runs);
            when(agentRunSessionLinker.sessionsOf(organizationId, runs)).thenReturn(Map.of(
                    owned.getId(), new AgentRunSession("sess-own", false),
                    foreign.getId(), new AgentRunSession("sess-foreign", true)));
            when(sessionQueryService.getReader(caller, organizationId))
                    .thenReturn(new SessionReaderInternal(false, Set.of(callerId, agentId)));

            // Act: the member opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: both runs are listed, only the owned agent's run keeps its session.
            assertThat(response.runs()).hasSize(2);
            AgentRunResponse ownedRow = response.runs().get(0);
            AgentRunResponse foreignRow = response.runs().get(1);
            assertThat(ownedRow.kayaSessionId()).isEqualTo("sess-own");
            assertThat(ownedRow.sessionUrl()).isEqualTo("https://claude.ai/code/owned");
            assertThat(foreignRow.agentUserId()).isEqualTo(otherAgentId);
            assertThat(foreignRow.kayaSessionId()).isNull();
            assertThat(foreignRow.sessionUrl()).isNull();
            assertThat(foreignRow.waiting()).isFalse();
        }

        @Test
        @DisplayName("A reader of every session sees the session of a run of any agent")
        void readerOfEverySession_seesTheSessionOfAnyAgent() {
            // Arrange: a run of an agent that is not in the reader's own users, read by an ADMIN's reader.
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT);
            run.setSessionUrl("https://claude.ai/code/session_1");
            when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
            when(agentRunSessionLinker.sessionsOf(organizationId, List.of(run)))
                    .thenReturn(Map.of(run.getId(), new AgentRunSession("sess-1", true)));
            when(sessionQueryService.getReader(caller, organizationId))
                    .thenReturn(new SessionReaderInternal(true, Set.of(callerId)));

            // Act: the ADMIN opens the ticket's runs.
            AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

            // Assert: the run carries its session.
            AgentRunResponse row = response.runs().getFirst();
            assertThat(row.kayaSessionId()).isEqualTo("sess-1");
            assertThat(row.sessionUrl()).isEqualTo("https://claude.ai/code/session_1");
            assertThat(row.waiting()).isTrue();
        }
    }

    /**
     * The runs list in Kaya: a queued run says why it has not started yet, a run that ended does not.
     */
    @Nested
    @DisplayName("Listing the organization's agent runs")
    class ListRuns {

        /**
         * A queued build held for another ticket names that ticket by key, read in the same query as the runs'
         * own tickets.
         */
        @Test
        @DisplayName("A queued run in the list names the ticket it is held for by key")
        void queuedRun_hasItsQueue() {
            // Arrange: an ADMIN lists a page with one queued build held for another ticket.
            callerHasRole(OrganizationMemberRole.ADMIN);
            UUID otherTicketId = UUID.randomUUID();
            givenRunsPage(List.of(aBuildHeldFor(otherTicketId)));
            // The run's ticket and the ticket it is held for are read in one query.
            when(agentTicketReader.findAllByIds(organizationId, Set.of(ticketId, otherTicketId)))
                    .thenReturn(Map.of(ticketId, ticket(), otherTicketId, anotherTicket(otherTicketId)));

            // Act: the ADMIN opens the runs list.
            Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

            // Assert: the row names its own ticket and, in its queue, the ticket it is held for.
            AgentRunListResponse row = page.getContent().getFirst();
            assertThat(row.ticketKey()).isEqualTo("KZN-311");
            assertThat(row.queue().waitingForTicketKey()).isEqualTo("KZN-312");
        }

        /**
         * A run that ended no longer waits to start, so it has no queue.
         */
        @Test
        @DisplayName("A run that ended has no queue in the list")
        void endedRun_hasNoQueue() {
            // Arrange: an ADMIN lists a page with one run that ended.
            callerHasRole(OrganizationMemberRole.ADMIN);
            givenRunsPage(List.of(run(AgentRunKind.BUILD, AgentRunState.SUCCEEDED, AT)));

            // Act: the ADMIN opens the runs list.
            Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

            // Assert: the row has no queue.
            assertThat(page.getContent().getFirst().queue()).isNull();
        }

        /**
         * A failed build run that opened a pull request shows its reason code, its ticket's title and the number,
         * state and check verdict of that pull request, from the one read of the page's pull requests.
         */
        @Test
        @DisplayName("A failed build run in the list shows its reason, ticket title and pull request")
        void failedBuildWithPullRequest_showsReasonTitleAndPullRequest() {
            // Arrange: an ADMIN lists a page with one failed build that opened a pull request with failed checks.
            callerHasRole(OrganizationMemberRole.ADMIN);
            AgentRun run = run(AgentRunKind.BUILD, AgentRunState.FAILED, AT);
            run.setFailureReason("VERIFICATION_FAILED");
            givenRunsPage(List.of(run));
            when(agentTicketReader.findAllByIds(organizationId, Set.of(ticketId)))
                    .thenReturn(Map.of(ticketId, ticket()));
            AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(organizationId, ticketId, run.getId());
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            when(agentPullRequestRepository.findAllByTicketIdIn(Set.of(ticketId))).thenReturn(List.of(pullRequest));

            // Act: the ADMIN opens the runs list.
            Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

            // Assert: the row shows the reason, the ticket's title and the pull request.
            AgentRunListResponse row = page.getContent().getFirst();
            assertThat(row.failureReason()).isEqualTo("VERIFICATION_FAILED");
            assertThat(row.ticketTitle()).isEqualTo("Title");
            assertThat(row.pullRequestNumber()).isEqualTo(7);
            assertThat(row.pullRequestState()).isEqualTo(AgentPullRequestState.OPEN);
            assertThat(row.pullRequestCiState()).isEqualTo(AgentPullRequestCiState.RED);
            verify(agentPullRequestRepository).findAllByTicketIdIn(Set.of(ticketId));
        }

        /**
         * A plan run of a ticket whose pull request another run opened shows no pull request, so the number,
         * state and check verdict of a row always describe the pull request its URL links.
         */
        @Test
        @DisplayName("A run that opened no pull request shows none, even when its ticket has one")
        void runThatOpenedNoPullRequest_showsNoneEvenWhenItsTicketHasOne() {
            // Arrange: an ADMIN lists a page with an ended plan run; a later build of the ticket opened a pull request.
            callerHasRole(OrganizationMemberRole.ADMIN);
            AgentRun planRun = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, AT);
            givenRunsPage(List.of(planRun));
            AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(organizationId, ticketId,
                    UUID.randomUUID());
            when(agentPullRequestRepository.findAllByTicketIdIn(Set.of(ticketId))).thenReturn(List.of(pullRequest));

            // Act: the ADMIN opens the runs list.
            Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

            // Assert: the plan run's row names no pull request.
            AgentRunListResponse row = page.getContent().getFirst();
            assertThat(row.pullRequestUrl()).isNull();
            assertThat(row.pullRequestNumber()).isNull();
            assertThat(row.pullRequestState()).isNull();
            assertThat(row.pullRequestCiState()).isNull();
        }
    }
}
