package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewCommentResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlan;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.CountingReviewComments;
import com.korur.oba.apps.kaya.agentwork.helper.ReviewEventFilter;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapperImpl;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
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
    private AgentPlanRepository agentPlanRepository;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private CountingReviewComments countingReviewComments;
    @Mock
    private ReviewEventFilter reviewEventFilter;
    @Mock
    private BoardAccessService boardAccessService;
    @Mock
    private BoardMemberQueryService boardMemberQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private GithubClient githubClient;
    @Mock
    private LoggingService loggingService;

    private AgentWorkQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID callerId = UUID.randomUUID();
    private final User caller = User.builder().id(callerId).kind(UserKind.HUMAN).build();

    @BeforeEach
    void setUp() {
        service = new AgentWorkQueryServiceImpl(agentRunRepository, agentPlanRepository, agentPullRequestRepository,
                agentRunQueryService, new AgentRunMapperImpl(), countingReviewComments, reviewEventFilter,
                boardAccessService, boardMemberQueryService, organizationMemberQueryService, userQueryService,
                githubClient, loggingService);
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

    private AgentPlan plan(AgentRun planRun, int versionNumber, AgentPlanState state) {
        return AgentPlan.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentId)
                .runId(planRun.getId())
                .versionNumber(versionNumber)
                .repositoryFullName(AgentPullRequestMocks.REPOSITORY)
                .content("1. Add the export.")
                .contentSha256("a".repeat(64))
                .fileScope(new String[] {"backend/src/main/java/com/example/"})
                .state(state)
                .createdAt(planRun.getCreatedAt())
                .build();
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
        AgentPlan rejected = plan(firstPlanRun, 1, AgentPlanState.REJECTED);
        UUID deciderId = UUID.randomUUID();
        rejected.setDecidedByUserId(deciderId);
        rejected.setDecidedAt(AT.minusSeconds(5400));
        rejected.setDecisionComment("Keep the old lookup.");
        AgentPlan proposed = plan(secondPlanRun, 2, AgentPlanState.PROPOSED);
        User decider = User.builder().id(deciderId).kind(UserKind.HUMAN)
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
        when(agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId))
                .thenReturn(List.of(secondPlanRun, firstPlanRun));
        when(agentPlanRepository.findAllByTicketIdOrderByVersionNumberDesc(ticketId))
                .thenReturn(List.of(proposed, rejected));
        when(userQueryService.getUserEntitiesByIds(List.of(deciderId))).thenReturn(List.of(decider));
        when(agentRunQueryService.isTicketChangedSincePlan(organizationId, proposed.getId())).thenReturn(true);
        when(agentRunQueryService.isTicketChangedSincePlan(organizationId, rejected.getId())).thenReturn(false);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        verify(boardAccessService).verifyTicketAccess(organizationId, boardId, ticketId, callerId,
                BoardMemberRole.VIEWER);
        assertThat(response.runs()).extracting(AgentRunResponse::id)
                .containsExactly(secondPlanRun.getId(), firstPlanRun.getId());
        assertThat(response.plans()).extracting(AgentPlanResponse::versionNumber).containsExactly(2, 1);
        AgentPlanResponse newest = response.plans().get(0);
        assertThat(newest.ticketChanged()).isTrue();
        assertThat(newest.servedTitle()).isEqualTo(TITLE);
        assertThat(newest.servedDescription()).isEqualTo(DESCRIPTION);
        assertThat(newest.decidedByFirstName()).isNull();
        assertThat(newest.fileScope()).containsExactly("backend/src/main/java/com/example/");
        AgentPlanResponse oldest = response.plans().get(1);
        assertThat(oldest.ticketChanged()).isFalse();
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
        AgentPlan proposed = plan(goneRun, 1, AgentPlanState.PROPOSED);
        when(agentPlanRepository.findAllByTicketIdOrderByVersionNumberDesc(ticketId)).thenReturn(List.of(proposed));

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
        verifyNoInteractions(organizationMemberQueryService, boardMemberQueryService);
    }

    @Test
    void getAgentWork_organizationMember_cannotDecide() {
        callerHasRole(OrganizationMemberRole.MEMBER);

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isFalse();
        verifyNoInteractions(boardMemberQueryService);
    }

    @Test
    void getAgentWork_adminWhoOnlyViewsTheBoard_cannotDecide() {
        callerHasRole(OrganizationMemberRole.ADMIN);
        when(boardMemberQueryService.getContributorBoardIds(callerId, organizationId))
                .thenReturn(List.of(UUID.randomUUID()));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isFalse();
    }

    @Test
    void getAgentWork_ownerWhoContributesToTheBoard_canDecide() {
        callerHasRole(OrganizationMemberRole.OWNER);
        when(boardMemberQueryService.getContributorBoardIds(callerId, organizationId)).thenReturn(List.of(boardId));

        AgentWorkResponse response = service.getAgentWork(caller, organizationId, boardId, ticketId);

        assertThat(response.callerCanDecide()).isTrue();
    }

    @Test
    void getAgentWork_callerNotOnTheBoard_throwsBeforeReadingAnything() {
        NotFoundException refusal = new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_MEMBER_FOUND,
                Map.of("boardId", boardId));
        when(boardAccessService.verifyTicketAccess(organizationId, boardId, ticketId, callerId,
                BoardMemberRole.VIEWER)).thenThrow(refusal);

        assertThatThrownBy(() -> service.getAgentWork(caller, organizationId, boardId, ticketId)).isSameAs(refusal);

        verifyNoInteractions(agentRunRepository, agentPlanRepository, agentPullRequestRepository, githubClient,
                countingReviewComments);
    }
}
