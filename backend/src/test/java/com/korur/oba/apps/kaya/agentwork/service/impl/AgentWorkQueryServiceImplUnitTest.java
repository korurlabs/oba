package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.junit.jupiter.api.BeforeEach;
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
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentWorkServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewCommentResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.CountingReviewComments;
import com.korur.oba.apps.kaya.agentwork.helper.ReviewEventFilter;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapperImpl;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentWorkQueryServiceImplUnitTest {

    private static final Instant AT = AgentPullRequestMocks.AT;
    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";
    private static final String OWNER_LOGIN = "agent-owner";
    private static final String REVIEWER_LOGIN = "reviewer-one";
    private static final String HELD_PATH = ".claude/settings.json";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private CountingReviewComments countingReviewComments;
    @Mock
    private ReviewEventFilter reviewEventFilter;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private AgentRunValidator agentRunValidator;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private GithubClient githubClient;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;
    @Mock
    private RunAgentReader runAgentReader;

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
                agentRunQueryService, new AgentRunMapperImpl(), countingReviewComments, reviewEventFilter,
                agentTicketQueryService, agentRunValidator, userAccessHelper, organizationMemberQueryService,
                userQueryService, githubClient, loggingService, agentRunSessionLinker, runAgentReader);
        lenient().when(agentTicketQueryService.findLiveOnBoard(organizationId, boardId, ticketId))
                .thenReturn(Optional.of(AgentTicket.builder().id(ticketId).organizationId(organizationId)
                        .boardId(boardId).build()));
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
        when(githubClient.isEnabledFor(organizationId)).thenReturn(true);
        return pullRequest;
    }

    private static AgentReviewComment comment(AgentReviewCommentKind kind, long id, String authorLogin, String path,
                                              String body) {
        return new AgentReviewComment(kind, id,
                "https://github.com/" + AgentPullRequestMocks.REPOSITORY + "/pull/7#" + id, authorLogin, path, null,
                body);
    }

    private void callerHasRole(OrganizationMemberRole role) {
        OrganizationMember member = mock(OrganizationMember.class);
        when(member.getRole()).thenReturn(role);
        when(organizationMemberQueryService.findMember(organizationId, callerId)).thenReturn(Optional.of(member));
    }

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
        assertThat(response.reviewComments()).isEmpty();
        assertThat(response.reviewCommentsUnavailable()).isFalse();
    }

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

    @Test
    void getAgentWork_noOpenPullRequest_showsTheNewestWithoutReadingGithub() {
        AgentPullRequest merged = AgentPullRequestMocks.openPullRequest(organizationId, ticketId, UUID.randomUUID());
        merged.setState(AgentPullRequestState.MERGED);
        when(agentPullRequestRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                .thenReturn(Optional.of(merged));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.pullRequest().state()).isEqualTo(AgentPullRequestState.MERGED);
        assertThat(response.pullRequest().number()).isEqualTo(7);
        assertThat(response.pullRequest().heldPaths()).isEmpty();
        assertThat(response.reviewComments()).isEmpty();
        assertThat(response.reviewCommentsUnavailable()).isFalse();
        verifyNoInteractions(githubClient, countingReviewComments, reviewEventFilter);
    }

    @Test
    void getAgentWork_pullRequestOfAnotherOrganization_isNotShown() {
        AgentPullRequest foreign = AgentPullRequestMocks.openPullRequest(UUID.randomUUID(), ticketId,
                UUID.randomUUID());
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.of(foreign));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.pullRequest()).isNull();
        verifyNoInteractions(githubClient, countingReviewComments);
    }

    @Test
    void getAgentWork_openPullRequest_listsCommentsAndMarksAgentOwnersOncePerAuthor() {
        AgentPullRequest pullRequest = openPullRequest();
        Set<UUID> owners = Set.of(UUID.randomUUID());
        when(countingReviewComments.read(pullRequest)).thenReturn(List.of(
                comment(AgentReviewCommentKind.REVIEW_COMMENT, 1L, REVIEWER_LOGIN, "src/menu.ts", "Rename this."),
                comment(AgentReviewCommentKind.ISSUE_COMMENT, 2L, OWNER_LOGIN, null, "Looks done."),
                comment(AgentReviewCommentKind.REVIEW, 3L, REVIEWER_LOGIN, null, null),
                comment(AgentReviewCommentKind.ISSUE_COMMENT, 4L, null, null, "From a deleted account.")));
        when(reviewEventFilter.agentOwnersOf(organizationId, AgentPullRequestMocks.REPOSITORY, 7)).thenReturn(owners);
        when(reviewEventFilter.isAgentPossible(organizationId, REVIEWER_LOGIN, owners)).thenReturn(false);
        when(reviewEventFilter.isAgentPossible(organizationId, OWNER_LOGIN, owners)).thenReturn(true);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.reviewCommentsUnavailable()).isFalse();
        assertThat(response.reviewComments()).extracting(AgentReviewCommentResponse::id)
                .containsExactly(1L, 2L, 3L, 4L);
        assertThat(response.reviewComments()).extracting(AgentReviewCommentResponse::kind)
                .containsExactly(AgentReviewCommentKind.REVIEW_COMMENT, AgentReviewCommentKind.ISSUE_COMMENT,
                        AgentReviewCommentKind.REVIEW, AgentReviewCommentKind.ISSUE_COMMENT);
        assertThat(response.reviewComments()).extracting(AgentReviewCommentResponse::agentPossible)
                .containsExactly(false, true, false, false);
        AgentReviewCommentResponse first = response.reviewComments().get(0);
        assertThat(first.authorLogin()).isEqualTo(REVIEWER_LOGIN);
        assertThat(first.path()).isEqualTo("src/menu.ts");
        assertThat(first.line()).isNull();
        assertThat(first.body()).isEqualTo("Rename this.");
        assertThat(response.reviewComments().get(2).body()).isNull();
        verify(reviewEventFilter, times(1)).isAgentPossible(organizationId, REVIEWER_LOGIN, owners);
        verify(reviewEventFilter, never()).isAgentPossible(eq(organizationId), eq(null), any());
    }

    @Test
    void getAgentWork_githubCannotBeRead_flagsTheReviewUnavailableAndLogsAnError() {
        AgentPullRequest pullRequest = openPullRequest();
        BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        when(countingReviewComments.read(pullRequest)).thenThrow(failure);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.reviewComments()).isEmpty();
        assertThat(response.reviewCommentsUnavailable()).isTrue();
        assertThat(response.pullRequest().state()).isEqualTo(AgentPullRequestState.OPEN);
        verify(loggingService).error(any(), eq(LogLayer.SERVICE),
                eq(AgentWorkServiceLogConstant.REVIEW_COMMENTS_UNREADABLE), eq(failure), eq(pullRequest.getId()),
                eq(AgentPullRequestMocks.REPOSITORY), eq(7));
        verifyNoInteractions(reviewEventFilter);
    }

    @Test
    void getAgentWork_githubNotConnected_flagsTheReviewUnavailableWithoutReading() {
        AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(organizationId, ticketId,
                UUID.randomUUID());
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.of(pullRequest));
        when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.reviewComments()).isEmpty();
        assertThat(response.reviewCommentsUnavailable()).isTrue();
        verify(loggingService).warn(any(), eq(LogLayer.SERVICE),
                eq(AgentWorkServiceLogConstant.REVIEW_COMMENTS_GITHUB_NOT_CONFIGURED), eq(pullRequest.getId()),
                eq(organizationId));
        verifyNoInteractions(countingReviewComments);
    }

    @Test
    void getAgentWork_heldPullRequest_showsTheHoldRoundsAndWaitingReview() {
        AgentPullRequest pullRequest = openPullRequest();
        pullRequest.setHeldRunKind(AgentRunKind.FIX);
        pullRequest.setHeldPaths(new String[] {HELD_PATH});
        pullRequest.setHeldHeadSha(AgentPullRequestMocks.HEAD_SHA);
        pullRequest.setCiState(AgentPullRequestCiState.RED);
        pullRequest.setCiRoundsUsed(2);
        pullRequest.setFixRunsUsed(1);
        pullRequest.setFixPending(true);
        when(countingReviewComments.read(pullRequest)).thenReturn(List.of());

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        AgentPullRequestResponse shown = response.pullRequest();
        assertThat(shown.repositoryFullName()).isEqualTo(AgentPullRequestMocks.REPOSITORY);
        assertThat(shown.number()).isEqualTo(7);
        assertThat(shown.url()).isEqualTo("https://github.com/" + AgentPullRequestMocks.REPOSITORY + "/pull/7");
        assertThat(shown.headBranch()).isEqualTo(AgentPullRequestMocks.HEAD_BRANCH);
        assertThat(shown.headSha()).isEqualTo(AgentPullRequestMocks.HEAD_SHA);
        assertThat(shown.state()).isEqualTo(AgentPullRequestState.OPEN);
        assertThat(shown.ciState()).isEqualTo(AgentPullRequestCiState.RED);
        assertThat(shown.ciRoundsUsed()).isEqualTo(2);
        assertThat(shown.fixRunsUsed()).isEqualTo(1);
        assertThat(shown.fixPending()).isTrue();
        assertThat(shown.heldRunKind()).isEqualTo(AgentRunKind.FIX);
        assertThat(shown.heldPaths()).containsExactly(HELD_PATH);
        assertThat(shown.heldHeadSha()).isEqualTo(AgentPullRequestMocks.HEAD_SHA);
        assertThat(response.reviewComments()).isEmpty();
        assertThat(response.reviewCommentsUnavailable()).isFalse();
        verifyNoInteractions(reviewEventFilter);
    }

    @Test
    void getAgentWork_agentCaller_cannotDecide() {
        User agent = User.builder().id(callerId).kind(UserKind.AGENT).build();

        AgentWorkResponse response = service.getAgentWork(agent, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isFalse();
        verifyNoInteractions(organizationMemberQueryService);
    }

    @Test
    void getAgentWork_organizationMember_cannotDecide() {
        callerHasRole(OrganizationMemberRole.MEMBER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isFalse();
    }

    @Test
    void getAgentWork_organizationAdmin_canDecide() {
        callerHasRole(OrganizationMemberRole.ADMIN);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isTrue();
    }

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

    @Test
    void getAgentWork_organizationAdmin_mayStartEveryAssignedAgentOrderedByName() {
        UUID ownAgentId = agentOwnedBy("reviewer", callerId);
        UUID otherAgentId = agentOwnedBy("Builder", UUID.randomUUID());
        when(agentTicketQueryService.findAssignedAgentIds(ticketId)).thenReturn(List.of(ownAgentId, otherAgentId));
        callerHasRole(OrganizationMemberRole.ADMIN);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).containsExactly(new AgentRef(otherAgentId, "Builder"),
                new AgentRef(ownAgentId, "reviewer"));
    }

    @Test
    void getAgentWork_organizationMember_mayStartOnlyTheAssignedAgentsTheyOwn() {
        UUID ownAgentId = agentOwnedBy("Builder", callerId);
        UUID otherAgentId = agentOwnedBy("Reviewer", UUID.randomUUID());
        when(agentTicketQueryService.findAssignedAgentIds(ticketId)).thenReturn(List.of(otherAgentId, ownAgentId));
        callerHasRole(OrganizationMemberRole.MEMBER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).containsExactly(new AgentRef(ownAgentId, "Builder"));
    }

    // Kaya shows the organization's agent list to an ADMIN or OWNER only, so each run names its own agent.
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

    @Test
    void getAgentWork_assignedIdThatIsNoAgentOfTheOrganization_isNotStartable() {
        UUID unknownId = UUID.randomUUID();
        when(agentTicketQueryService.findAssignedAgentIds(ticketId)).thenReturn(List.of(unknownId));
        when(userQueryService.findAgent(organizationId, unknownId)).thenReturn(Optional.empty());
        callerHasRole(OrganizationMemberRole.ADMIN);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).isEmpty();
    }

    @Test
    void getAgentWork_agentCaller_mayStartNoAgentEvenItsOwn() {
        User agentCaller = User.builder().id(callerId).kind(UserKind.AGENT).build();
        UUID assignedAgentId = agentOwnedBy("Builder", callerId);
        when(agentTicketQueryService.findAssignedAgentIds(ticketId)).thenReturn(List.of(assignedAgentId));

        AgentWorkResponse response = service.getAgentWork(agentCaller, organizationId, boardId, ticketId);

        assertThat(response.startableAgents()).isEmpty();
        verify(userQueryService, never()).findAgent(any(), any());
    }

    @Test
    void getAgentWork_ticketNotOnTheBoard_throwsBeforeReadingAnything() {
        UUID otherBoardId = UUID.randomUUID();
        NotFoundException missing = new NotFoundException(ExceptionDomainKayaError.AGW_TICKET_NOT_FOUND, Map.of());
        when(agentTicketQueryService.findLiveOnBoard(organizationId, otherBoardId, ticketId))
                .thenReturn(Optional.empty());
        when(agentRunValidator.ticketNotInBoard(otherBoardId, ticketId)).thenReturn(missing);

        assertThatThrownBy(() -> service.getAgentWork(caller, organizationId, otherBoardId, ticketId))
                .isSameAs(missing);

        verifyNoInteractions(agentRunRepository, agentPlanReader, agentPullRequestRepository, githubClient,
                countingReviewComments, userAccessHelper);
    }

    @Test
    void getAgentWork_callerNeitherAdminNorOwnerOfTheTicketsAgents_throwsBeforeReadingThePlans() {
        UUID assignedAgentId = UUID.randomUUID();
        AgentRun run = run(AgentRunKind.PLAN, AgentRunState.SUCCEEDED, Instant.parse("2026-04-01T10:00:00Z"));
        when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(List.of(run));
        when(agentTicketQueryService.findAssignedAgentIds(ticketId)).thenReturn(List.of(assignedAgentId));
        ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
        doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(caller, organizationId,
                Set.of(assignedAgentId, run.getAgentUserId()));

        assertThatThrownBy(() -> service.getAgentWork(caller, organizationId, boardId, ticketId)).isSameAs(refused);

        verifyNoInteractions(agentPlanReader, agentPullRequestRepository, githubClient, countingReviewComments);
    }

    // --- The runs list ---

    private void givenRunsPage(List<AgentRun> runs) {
        when(agentRunRepository.findAll(ArgumentMatchers.<Specification<AgentRun>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(runs));
    }

    @Test
    void listRuns_adminOrOwner_listsEveryRunWithoutReadingOwnedAgents() {
        callerHasRole(OrganizationMemberRole.ADMIN);
        AgentRun run = run(AgentRunKind.BUILD, AgentRunState.RUNNING, AT);
        givenRunsPage(List.of(run));
        when(agentTicketQueryService.findAllByIds(Set.of(ticketId))).thenReturn(Map.of(ticketId,
                AgentTicket.builder().id(ticketId).key("KZN-311").boardId(boardId).build()));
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

    @Test
    void listRuns_fixRun_namesTheNewestPullRequestOpenedBeforeItWasQueued() {
        callerHasRole(OrganizationMemberRole.OWNER);
        AgentRun fix = run(AgentRunKind.FIX, AgentRunState.QUEUED, AT);
        AgentRun build = run(AgentRunKind.BUILD, AgentRunState.SUCCEEDED, AT.minusSeconds(7200));
        givenRunsPage(List.of(fix, build));
        AgentPullRequest older = AgentPullRequest.builder().id(UUID.randomUUID()).ticketId(ticketId)
                .agentRunId(UUID.randomUUID()).url("https://github.com/korurlabs/loop-it/pull/5")
                .createdAt(AT.minusSeconds(5400)).build();
        AgentPullRequest newer = AgentPullRequest.builder().id(UUID.randomUUID()).ticketId(ticketId)
                .agentRunId(UUID.randomUUID()).url("https://github.com/korurlabs/loop-it/pull/7")
                .createdAt(AT.minusSeconds(60)).build();
        AgentPullRequest later = AgentPullRequest.builder().id(UUID.randomUUID()).ticketId(ticketId)
                .agentRunId(UUID.randomUUID()).url("https://github.com/korurlabs/loop-it/pull/9")
                .createdAt(AT.plusSeconds(60)).build();
        when(agentPullRequestRepository.findAllByTicketIdIn(Set.of(ticketId)))
                .thenReturn(List.of(older, later, newer));

        Page<AgentRunListResponse> page = service.listRuns(caller, organizationId, new AgentRunQueryRequest());

        assertThat(page.getContent()).extracting(AgentRunListResponse::pullRequestUrl)
                .containsExactly("https://github.com/korurlabs/loop-it/pull/7", null);
        assertThat(page.getContent()).extracting(AgentRunListResponse::waiting).containsExactly(false, false);
    }
}
