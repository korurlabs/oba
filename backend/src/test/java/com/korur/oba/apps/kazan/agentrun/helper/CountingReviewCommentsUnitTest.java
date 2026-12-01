package com.korur.oba.apps.kazan.agentrun.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunQueryService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.MARKER;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.openPullRequest;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * The review a person may still send to the agent: only what the filter counts, only what was written
 * after the newest FIX run took its comments, oldest first, and never a partial list.
 */
@ExtendWith(MockitoExtension.class)
class CountingReviewCommentsUnitTest {

    private static final String URL = "https://github.com/" + REPOSITORY + "/pull/7";

    @Mock
    private GithubClient githubClient;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    private CountingReviewComments countingReviewComments;
    private AgentPullRequest pullRequest;

    @BeforeEach
    void setUp() {
        countingReviewComments = new CountingReviewComments(githubClient,
                new ReviewEventFilter(agentRunQueryService, organizationMemberQueryService), agentRunRepository);
        pullRequest = openPullRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    void afterTheNewestServedFixRun_keepsOnlyLaterCountingComments_oldestFirst() {
        stubBoundary(Optional.of(AT));
        when(githubClient.listReviews(REPOSITORY, 7)).thenReturn(List.of(
                new GithubReviewPayload(1L, "reviewer-one", "User", "CHANGES_REQUESTED", "Already sent", "c1",
                        URL + "#pullrequestreview-1", AT.minusSeconds(60)),
                new GithubReviewPayload(2L, "reviewer-one", "User", "COMMENTED", "Split this method", "c2",
                        URL + "#pullrequestreview-2", AT.plusSeconds(300))));
        when(githubClient.listReviewComments(REPOSITORY, 7)).thenReturn(List.of(
                new GithubReviewCommentPayload(3L, 2L, null, "reviewer-one", "User", "Rename this", "src/menu.ts",
                        "c2", URL + "#discussion_r3", AT.plusSeconds(120)),
                new GithubReviewCommentPayload(4L, null, null, "agent-owner", "User", MARKER + " Done", "src/menu.ts",
                        "c2", URL + "#discussion_r4", AT.plusSeconds(130))));
        when(githubClient.listIssueComments(REPOSITORY, 7)).thenReturn(List.of(
                new GithubIssueCommentPayload(5L, "ci-bot", "Bot", "Coverage dropped", URL + "#issuecomment-5",
                        AT.plusSeconds(200)),
                new GithubIssueCommentPayload(6L, "reviewer-two", "User", "And add a test", URL + "#issuecomment-6",
                        AT.plusSeconds(240))));

        List<AgentReviewComment> comments = countingReviewComments.read(pullRequest);

        assertEquals(List.of(
                new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT, 3L, URL + "#discussion_r3",
                        "reviewer-one", "src/menu.ts", null, "Rename this"),
                new AgentReviewComment(AgentReviewCommentKind.ISSUE_COMMENT, 6L, URL + "#issuecomment-6",
                        "reviewer-two", null, null, "And add a test"),
                new AgentReviewComment(AgentReviewCommentKind.REVIEW, 2L, URL + "#pullrequestreview-2",
                        "reviewer-one", null, null, "Split this method")), comments);
    }

    @Test
    void noServedFixRun_keepsEveryCountingComment() {
        stubBoundary(Optional.empty());
        when(githubClient.listReviews(REPOSITORY, 7)).thenReturn(List.of(
                new GithubReviewPayload(1L, "reviewer-one", "User", "CHANGES_REQUESTED", "Rework the menu", "c1",
                        URL + "#pullrequestreview-1", AT.minusSeconds(60))));
        when(githubClient.listReviewComments(REPOSITORY, 7)).thenReturn(List.of());
        when(githubClient.listIssueComments(REPOSITORY, 7)).thenReturn(List.of());

        List<AgentReviewComment> comments = countingReviewComments.read(pullRequest);

        assertEquals(List.of(new AgentReviewComment(AgentReviewCommentKind.REVIEW, 1L, URL + "#pullrequestreview-1",
                "reviewer-one", null, null, "Rework the menu")), comments);
    }

    // A list read in part would let a send refuse a comment the person saw, or a panel hide one.
    @Test
    void githubFailure_isThrownNotReturnedAsAShorterList() {
        stubBoundary(Optional.empty());
        IllegalStateException down = new IllegalStateException("GitHub is down");
        when(githubClient.listReviews(REPOSITORY, 7)).thenThrow(down);

        assertSame(down, assertThrows(IllegalStateException.class, () -> countingReviewComments.read(pullRequest)));
    }

    private void stubBoundary(Optional<Instant> boundary) {
        when(agentRunRepository.findLatestServedCreatedAt(pullRequest.getTicketId(), AgentRunKind.FIX,
                AgentRunState.QUEUED)).thenReturn(boundary);
    }
}
