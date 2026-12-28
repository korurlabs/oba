package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.service.AgentReviewService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunSweepService;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.util.JsonUtil;

/**
 * The sweep's asks for the reviewer agent's review against the real application and database. An agent run's
 * open pull request whose head no delivery asked a review for, because the delivery was lost or blocked, is asked
 * for by the next sweep, and the record of that ask keeps the following sweeps and a late delivery's head from being
 * asked for again before the wait has passed. GitHub is played by the GitHub client spies, which show the pull request
 * open at the recorded head, and the routine vendor by the spy every fire is counted on.
 */
class AgentRunReviewSweepIT extends AbstractAgentRunIT {

    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String NODE_ID = "PR_kwDOAgentSweep";

    @Autowired
    private AgentRunSweepService agentRunSweepService;
    @Autowired
    private AgentReviewService agentReviewService;
    @Autowired
    private AgentReviewProperties agentReviewProperties;
    @Autowired
    private GithubClient githubClient;
    @Autowired
    private GithubReviewerClient githubReviewerClient;
    @Autowired
    private GithubApprovalsClient githubApprovalsClient;

    private UUID configuredAgentUserId;
    private List<String> configuredRepositories;
    private int number;
    private UUID pullRequestId;
    private GithubPullRequestPayload pullRequestOnGithub;

    @BeforeEach
    void setUpUnreviewedPullRequest() throws Exception {
        // The reviewer agent may review the repository, and the owner who opened the pull request is a member.
        String reviewerAgentId = fireableAgent();
        configuredAgentUserId = agentReviewProperties.getAgentUserId();
        configuredRepositories = agentReviewProperties.getRepositories();
        agentReviewProperties.setAgentUserId(UUID.fromString(reviewerAgentId));
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY));
        String memberLogin = "owner-" + uniqueSuffix();
        jdbcTemplate.update("UPDATE shrine.organization_members SET github_login = ? WHERE id = ?", memberLogin,
                tenant.owner().getId());

        // An agent's build run opened the pull request at the head, and no review was asked for it yet.
        BuildRun build = queuedBuildRun(fireableAgent());
        number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        pullRequestId = jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?)
                RETURNING id
                """, UUID.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY,
                number, "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, HEAD_SHA);

        // GitHub shows the pull request open at that head, into the default branch, from the same repository.
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        pullRequestOnGithub = new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, memberLogin,
                "MEMBER", Instant.parse("2026-12-10T08:00:00Z"),
                "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, "claude/review", "main", HEAD_SHA,
                APPROVAL_REPOSITORY, null, "main", NODE_ID, null, null, List.of());
        doReturn(Optional.of(pullRequestOnGithub)).when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);

        // Only the fires of the sweep are counted.
        awaitFireRoundsDone();
        clearInvocations(anthropicRoutineClient);
    }

    @AfterEach
    void restoreReviewer() {
        agentReviewProperties.setAgentUserId(configuredAgentUserId);
        agentReviewProperties.setRepositories(configuredRepositories);
    }

    /** A head that waits for a review is asked for once, and a sweep within the wait does not ask again. */
    @Test
    @DisplayName("One sweep asks once for an unreviewed head, and the next sweep within the wait asks nothing")
    void askForMissingReviews_unreviewedHead_asksOnceAndNotAgainWithinTheWait() {
        // Act: two sweeps run one after the other, well within the wait.
        agentRunSweepService.askForMissingReviews();
        agentRunSweepService.askForMissingReviews();

        // Assert: the reviewer's routine was fired once, for the repository, the number and the head.
        ArgumentCaptor<String> fireText = ArgumentCaptor.forClass(String.class);
        verify(anthropicRoutineClient).fire(anyString(), anyString(), fireText.capture());
        assertThat(JsonUtil.fromJson(fireText.getValue(), Map.class)).isEqualTo(Map.of("v", 1, "kind", "PR_REVIEW",
                "repository", APPROVAL_REPOSITORY, "number", number, "headSha", HEAD_SHA));
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", HEAD_SHA, "review_fire_count", 1));
    }

    /** A head whose last ask brought no verdict within the wait is asked for again, and counted as its second. */
    @Test
    @DisplayName("A sweep after the wait asks again for a head that still has no verdict")
    void askForMissingReviews_afterTheWait_asksAgain() {
        // Arrange: the first sweep asked, and that ask is moved back past the wait.
        agentRunSweepService.askForMissingReviews();
        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET review_fired_at = now() - interval '31 minutes' "
                + "WHERE id = ?", pullRequestId);
        clearInvocations(anthropicRoutineClient);

        // Act: the next sweep runs.
        agentRunSweepService.askForMissingReviews();

        // Assert: the reviewer's routine was fired again, and the head counts two asks.
        verify(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", HEAD_SHA, "review_fire_count", 2));
    }

    /** A delivery that asked for the head records its ask, so the sweep does not ask for it again within the wait. */
    @Test
    @DisplayName("A head a delivery asked for is not asked for again by the sweep within the wait")
    void askForMissingReviews_headAskedByADelivery_asksNothing() {
        // Arrange: a delivery recorded its ask for the head, as the webhook listener does before its fire.
        agentReviewService.recordReviewAsk(tenant.organization().getId(), APPROVAL_REPOSITORY.toUpperCase(), number,
                HEAD_SHA);

        // Act: the sweep runs.
        agentRunSweepService.askForMissingReviews();

        // Assert: the sweep fired nothing, and the delivery's ask stays the only one.
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", HEAD_SHA, "review_fire_count", 1));
    }

    /** A verdict that lands after the sweep read the row and before its claim keeps the head from another ask. */
    @Test
    @DisplayName("A verdict posted while the sweep reads GitHub keeps the sweep from asking for that head")
    void askForMissingReviews_verdictPostedBeforeTheClaim_asksNothing() {
        // Arrange: the reviewer agent's verdict on the head is recorded while the sweep reads the pull request on
        // GitHub, which is after the sweep read the row and before it claims the ask.
        doAnswer((InvocationOnMock invocation) -> {
            jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET reviewed_head_sha = ? WHERE id = ?", HEAD_SHA,
                    pullRequestId);
            return Optional.of(pullRequestOnGithub);
        }).when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);

        // Act: the sweep runs.
        agentRunSweepService.askForMissingReviews();

        // Assert: the sweep fired nothing, and no ask was recorded for the head.
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(jdbcTemplate.queryForObject("SELECT review_fire_count FROM kaya.agent_pull_requests WHERE id = ?",
                Integer.class, pullRequestId)).isZero();
    }

    /** Every sweep judges a head outside the folder again, but turns off and reports only what is still open. */
    @Test
    @DisplayName("Two sweeps of a head outside the folder turn auto-merge off once, comment once and ask nothing")
    void askForMissingReviews_pushOutsideTheFolder_turnsAutoMergeOffOnceAndAsksNothing() {
        // Arrange: the review list limits the agent to one folder, the pushed head changes a file outside it, and
        // auto-merge is on until the first sweep turns it off.
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY + ":apps/web"));
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("backend/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "refs/heads/main", HEAD_SHA);
        doReturn(true, false).when(githubReviewerClient).isAutoMergeOn(APPROVAL_REPOSITORY, number);
        doNothing().when(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);

        // Act: two sweeps run one after the other.
        agentRunSweepService.askForMissingReviews();
        agentRunSweepService.askForMissingReviews();

        // Assert: both sweeps looked at auto-merge, and only the first one turned it off.
        verify(githubReviewerClient, times(2)).isAutoMergeOn(APPROVAL_REPOSITORY, number);
        verify(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
        // Assert: the head is stored as refused, the ticket heard of it once, and no review was asked for.
        assertThat(jdbcTemplate.queryForObject("SELECT folder_refused_head_sha FROM kaya.agent_pull_requests "
                + "WHERE id = ?", String.class, pullRequestId)).isEqualTo(HEAD_SHA);
        assertThat(count("SELECT count(*) FROM kazan.comments c JOIN kaya.agent_pull_requests p "
                + "ON p.ticket_id = c.ticket_id WHERE p.id = ? AND strpos(c.content, 'not shown to stay inside') > 0",
                pullRequestId)).isEqualTo(1L);
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks().get("review_fire_count")).isEqualTo(0);
    }

    /** The head last asked for and how often, as the pull request's row holds them. */
    private Map<String, Object> asks() {
        return jdbcTemplate.queryForMap("SELECT review_fired_head_sha, review_fire_count FROM kaya.agent_pull_requests "
                + "WHERE id = ?", pullRequestId);
    }
}
