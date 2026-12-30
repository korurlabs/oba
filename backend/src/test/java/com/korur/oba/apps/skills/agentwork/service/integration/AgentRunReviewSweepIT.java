package com.korur.oba.apps.skills.agentwork.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.invocation.InvocationOnMock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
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
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.service.AgentReviewService;
import com.korur.oba.apps.skills.agentwork.service.AgentRunSweepService;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.util.JsonUtil;

/**
 * The sweep's asks for the reviewer agent's review against the real application and database. An agent run's
 * open pull request whose head has no recorded ask, because the delivery was lost or blocked or came before Skills had
 * the pull request, is asked for by the first sweep after the wait since Skills recorded that head. The record of an ask,
 * by the sweep or by a delivery, keeps the following sweeps from asking for that head again before the wait has passed.
 * GitHub is played by the GitHub client spies, which show the pull request open at the recorded head, and the routine
 * vendor by the spy every fire is counted on. The sweep that reads the pull requests reports an open code quality
 * warning on the same row, and tries the merge of an approved head that stays out of the merge queue again.
 */
class AgentRunReviewSweepIT extends AbstractAgentRunIT {

    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String NEW_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";
    private static final String NODE_ID = "PR_kwDOAgentSweep";
    /** Just past the 30 minutes the sweep waits before it asks for a head again, or for the first time. */
    private static final int MINUTES_PAST_THE_WAIT = 31;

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
    private BuildRun build;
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

        // An agent's build run opened the pull request at the head longer than the wait ago and has ended, and no
        // review was asked for it yet, so the sweep is due to ask.
        build = queuedBuildRun(fireableAgent());
        endBuildRun();
        number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        pullRequestId = insertPullRequest(MINUTES_PAST_THE_WAIT);

        // GitHub shows the pull request open at that head, into the default branch, from the same repository.
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        pullRequestOnGithub = openPullRequestAt(memberLogin, HEAD_SHA);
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
        jdbcTemplate.update("UPDATE skills.agent_pull_requests SET review_fired_at = now() - interval '31 minutes' "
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

    /**
     * A delivery normally comes before Skills has the pull request's row, so its ask is recorded nowhere; the wait since
     * the row was created keeps the sweep from asking a second time.
     */
    @Test
    @DisplayName("A head a delivery asked for before Skills had the pull request is not asked for by the next sweep")
    void askForMissingReviews_deliveryBeforeTheRow_asksNothing() {
        // Arrange: the delivery asks while Skills has no row of the pull request, and the row is created after it.
        jdbcTemplate.update("DELETE FROM skills.agent_pull_requests WHERE id = ?", pullRequestId);
        agentReviewService.recordReviewAsk(tenant.organization().getId(), APPROVAL_REPOSITORY, number, HEAD_SHA);
        pullRequestId = insertPullRequest(0);

        // Act: the sweep runs right after the row was created.
        agentRunSweepService.askForMissingReviews();

        // Assert: the sweep fired nothing, and the row holds no ask.
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks().get("review_fired_head_sha")).isNull();
        assertThat(asks().get("review_fire_count")).isEqualTo(0);
    }

    /** A lost delivery is made up for once: not before the wait has passed, and not again right after the ask. */
    @Test
    @DisplayName("A head whose delivery was lost is asked for exactly once, by the first sweep after the wait")
    void askForMissingReviews_lostDelivery_asksExactlyOnceAfterTheWait() {
        // Arrange: Skills recorded the pull request just now, and no delivery asked for its head.
        setPullRequestCreatedMinutesAgo(0);

        // Act and assert: a sweep within the wait fires nothing.
        agentRunSweepService.askForMissingReviews();
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());

        // Act and assert: the first sweep after the wait fires once.
        setPullRequestCreatedMinutesAgo(MINUTES_PAST_THE_WAIT);
        agentRunSweepService.askForMissingReviews();
        verify(anthropicRoutineClient).fire(anyString(), anyString(), anyString());

        // Act and assert: one more sweep adds no fire, and the row counts the one ask.
        agentRunSweepService.askForMissingReviews();
        verify(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", HEAD_SHA, "review_fire_count", 1));
    }

    /** An approval during an open run is refused, so the ask waits for the run and is then made once. */
    @Test
    @DisplayName("A due head is not asked for while its ticket has an open run, and once by the next sweep after it")
    void askForMissingReviews_openRun_asksOnceAfterItEnded() {
        // Arrange: the wait since Skills recorded the head has passed, but the ticket's run is open.
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'QUEUED'::skills_agent_run_state_enum, "
                + "finished_at = NULL WHERE id = ?::uuid", build.runId());

        // Act and assert: a sweep during the run fires nothing and records no ask.
        agentRunSweepService.askForMissingReviews();
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks().get("review_fire_count")).isEqualTo(0);

        // Act: the run ends, and the next sweep runs.
        endBuildRun();
        agentRunSweepService.askForMissingReviews();

        // Assert: the reviewer's routine was fired once, and the row counts the one ask.
        verify(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", HEAD_SHA, "review_fire_count", 1));
    }

    /** A new commit gets its own wait, however old the pull request is, so only its delivery asks for it. */
    @Test
    @DisplayName("A new commit on an older pull request is asked for by its delivery only, not by the sweeps around it")
    void askForMissingReviews_newCommitOnAnOlderPullRequest_leavesTheAskToItsDelivery() {
        // Arrange: the older head was asked for, and then a new commit moved the head on Skills' row and on GitHub.
        agentReviewService.recordReviewAsk(tenant.organization().getId(), APPROVAL_REPOSITORY, number, HEAD_SHA);
        jdbcTemplate.update("UPDATE skills.agent_pull_requests SET head_sha = ?, head_pushed_at = now() WHERE id = ?",
                NEW_HEAD_SHA, pullRequestId);
        doReturn(Optional.of(openPullRequestAt(pullRequestOnGithub.authorLogin(), NEW_HEAD_SHA)))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);

        // Act and assert: a sweep before the new commit's delivery fires nothing and leaves the older head's ask.
        agentRunSweepService.askForMissingReviews();
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", HEAD_SHA, "review_fire_count", 1));

        // Act: the delivery records its ask for the new commit, and another sweep runs.
        agentReviewService.recordReviewAsk(tenant.organization().getId(), APPROVAL_REPOSITORY, number, NEW_HEAD_SHA);
        agentRunSweepService.askForMissingReviews();

        // Assert: the sweep fired nothing, and the delivery's ask is the first and only one for the new commit.
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", NEW_HEAD_SHA, "review_fire_count", 1));
    }

    /** A new commit whose delivery was lost is made up for after its own wait, and its asks count from one. */
    @Test
    @DisplayName("A new commit whose delivery was lost is asked for exactly once after its wait, as its first ask")
    void askForMissingReviews_newCommitWhoseDeliveryWasLost_asksOnceAfterTheWait() {
        // Arrange: the older head was asked for, a new commit moved the head longer than the wait ago, and no
        // delivery asked for it.
        agentReviewService.recordReviewAsk(tenant.organization().getId(), APPROVAL_REPOSITORY, number, HEAD_SHA);
        jdbcTemplate.update("UPDATE skills.agent_pull_requests SET head_sha = ?, "
                + "head_pushed_at = now() - make_interval(mins => ?) WHERE id = ?",
                NEW_HEAD_SHA, MINUTES_PAST_THE_WAIT, pullRequestId);
        doReturn(Optional.of(openPullRequestAt(pullRequestOnGithub.authorLogin(), NEW_HEAD_SHA)))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);

        // Act: two sweeps run one after the other.
        agentRunSweepService.askForMissingReviews();
        agentRunSweepService.askForMissingReviews();

        // Assert: the sweeps fired once, and the row counts one ask for the new commit.
        verify(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        assertThat(asks()).isEqualTo(Map.of("review_fired_head_sha", NEW_HEAD_SHA, "review_fire_count", 1));
    }

    /** A verdict that lands after the sweep read the row and before its claim keeps the head from another ask. */
    @Test
    @DisplayName("A verdict posted while the sweep reads GitHub keeps the sweep from asking for that head")
    void askForMissingReviews_verdictPostedBeforeTheClaim_asksNothing() {
        // Arrange: the reviewer agent's verdict on the head is recorded while the sweep reads the pull request on
        // GitHub, which is after the sweep read the row and before it claims the ask.
        doAnswer((InvocationOnMock invocation) -> {
            jdbcTemplate.update("UPDATE skills.agent_pull_requests SET reviewed_head_sha = ? WHERE id = ?", HEAD_SHA,
                    pullRequestId);
            return Optional.of(pullRequestOnGithub);
        }).when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);

        // Act: the sweep runs.
        agentRunSweepService.askForMissingReviews();

        // Assert: the sweep fired nothing, and no ask was recorded for the head.
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(jdbcTemplate.queryForObject("SELECT review_fire_count FROM skills.agent_pull_requests WHERE id = ?",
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
        assertThat(jdbcTemplate.queryForObject("SELECT folder_refused_head_sha FROM skills.agent_pull_requests "
                + "WHERE id = ?", String.class, pullRequestId)).isEqualTo(HEAD_SHA);
        assertThat(count("SELECT count(*) FROM kazan.comments c JOIN skills.agent_pull_requests p "
                + "ON p.ticket_id = c.ticket_id WHERE p.id = ? AND strpos(c.content, 'not shown to stay inside') > 0",
                pullRequestId)).isEqualTo(1L);
        verify(anthropicRoutineClient, never()).fire(anyString(), anyString(), anyString());
        assertThat(asks().get("review_fire_count")).isEqualTo(0);
    }

    // The head is recorded with the report, so a warning that stays open is not told on every sweep.
    @Test
    @DisplayName("Two sweeps over an open code quality warning leave one comment, one check run and the stored head")
    void reconcilePullRequests_openCodeQualityWarning_reportsTheHeadOnce() {
        // Arrange: the pull request is older than the wait of a warning, and its head changes no agent configuration.
        setPullRequestCreatedMinutesAgo(16);
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("backend/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "main", HEAD_SHA);
        // Arrange: no run is open, so the sweep also reads the CI of the head, which has not started yet.
        doReturn(List.of()).when(githubClient).listWorkflowRuns(APPROVAL_REPOSITORY, HEAD_SHA);
        // Arrange: GitHub shows an open warning on the head, and takes the check run.
        doReturn(true).when(githubReviewerClient).isTokenSet();
        doReturn(new GithubMergeStatePayload(HEAD_SHA, true, false, "BLOCKED", false, false)).when(githubReviewerClient)
                .readMergeState(APPROVAL_REPOSITORY, number, NODE_ID);
        doReturn(true).when(githubApprovalsClient).isConfigured();
        doReturn(1L).when(githubApprovalsClient).createCodeQualityCheckRun(APPROVAL_REPOSITORY, HEAD_SHA,
                pullRequestId.toString());

        // Act: two sweeps run one after the other.
        agentRunSweepService.reconcilePullRequests();
        agentRunSweepService.reconcilePullRequests();

        // Assert: both sweeps read the warning, and the head was reported once and stored.
        verify(githubReviewerClient, times(2)).readMergeState(APPROVAL_REPOSITORY, number, NODE_ID);
        verify(githubApprovalsClient).createCodeQualityCheckRun(APPROVAL_REPOSITORY, HEAD_SHA,
                pullRequestId.toString());
        assertThat(count("SELECT count(*) FROM kazan.comments c JOIN skills.agent_pull_requests p "
                + "ON p.ticket_id = c.ticket_id WHERE p.id = ? AND strpos(c.content, 'open code quality warning') > 0",
                pullRequestId)).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT code_quality_head_sha FROM skills.agent_pull_requests "
                + "WHERE id = ?", String.class, pullRequestId)).isEqualTo(HEAD_SHA);
    }

    // The wait starts at the first sighting, and the attempt starts it again, so sweeps in a row send nothing more.
    @Test
    @DisplayName("A stuck head is first only noted, then gets auto-merge off and on once after the wait")
    void reconcilePullRequests_stuckHead_turnsAutoMergeOffAndOnOnceAfterTheWait() {
        // Arrange: the approved head is stuck, and GitHub accepts the turn-on.
        anApprovedHeadIsStuck();
        doNothing().when(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);

        // Act and assert: the first sweep stores the sighting and sends nothing.
        agentRunSweepService.reconcilePullRequests();
        assertThat(mergeRetry()).isEqualTo(Map.of("merge_stuck_head_sha", HEAD_SHA, "waiting", true,
                "merge_retry_count", 0, "merge_retry_open", false, "merge_left_to_person", false));
        verify(githubReviewerClient, never()).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);

        // Act: the wait passes, and two sweeps run one after the other.
        passTheMergeRetryWait();
        agentRunSweepService.reconcilePullRequests();
        agentRunSweepService.reconcilePullRequests();

        // Assert: only one of them turned auto-merge off and then on at the head, and one closed attempt is stored.
        InOrder order = inOrder(githubReviewerClient);
        order.verify(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
        order.verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
        verify(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
        verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
        assertThat(mergeRetry()).isEqualTo(Map.of("merge_stuck_head_sha", HEAD_SHA, "waiting", true,
                "merge_retry_count", 1, "merge_retry_open", false, "merge_left_to_person", false));
    }

    // A head left to a person is not tried again, so its ticket hears of it once.
    @Test
    @DisplayName("A turn-on that fails leaves one ticket comment, also after another sweep past the wait")
    void reconcilePullRequests_turnOnFails_tellsTheTicketOnce() {
        // Arrange: the approved head is stuck since before the wait, and GitHub refuses the turn-on.
        anApprovedHeadIsStuck();
        doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE)).when(githubReviewerClient)
                .enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
        agentRunSweepService.reconcilePullRequests();

        // Act: two sweeps run, each after the wait has passed.
        passTheMergeRetryWait();
        agentRunSweepService.reconcilePullRequests();
        passTheMergeRetryWait();
        agentRunSweepService.reconcilePullRequests();

        // Assert: the turn-on was sent once, the head is left to a person, and the ticket has one comment.
        verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
        assertThat(mergeRetry()).isEqualTo(Map.of("merge_stuck_head_sha", HEAD_SHA, "waiting", true,
                "merge_retry_count", 1, "merge_retry_open", false, "merge_left_to_person", true));
        assertThat(count("SELECT count(*) FROM kazan.comments c JOIN skills.agent_pull_requests p "
                + "ON p.ticket_id = c.ticket_id WHERE p.id = ? AND strpos(c.content, 'automatic merge off on') > 0",
                pullRequestId)).isEqualTo(1L);
    }

    // The reviewed head is approved, mergeable and cleared, with auto-merge on, but not in the merge queue.
    private void anApprovedHeadIsStuck() {
        jdbcTemplate.update("UPDATE skills.agent_pull_requests SET reviewed_head_sha = ? WHERE id = ?", HEAD_SHA,
                pullRequestId);
        // The head changes no agent configuration, its CI has not started, and the repository has no size check.
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("backend/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "main", HEAD_SHA);
        doReturn(List.of()).when(githubClient).listWorkflowRuns(APPROVAL_REPOSITORY, HEAD_SHA);
        doReturn(new GithubCheckRunListPayload(List.of(), true)).when(githubReviewerClient).listCheckRuns(
                APPROVAL_REPOSITORY, number, HEAD_SHA, AgentReviewConstant.AUTO_MERGE_SIZE_CHECK_NAME,
                GithubConstant.GITHUB_ACTIONS_APP_ID);
        // GitHub shows the stuck pull request on every read, and takes the turn-off.
        doReturn(true).when(githubReviewerClient).isTokenSet();
        doReturn(new GithubMergeStatePayload(HEAD_SHA, false, true, "CLEAN", true, false)).when(githubReviewerClient)
                .readMergeState(APPROVAL_REPOSITORY, number, NODE_ID);
        doReturn(true).when(githubReviewerClient).isAutoMergeOn(APPROVAL_REPOSITORY, number);
        doNothing().when(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
    }

    // Moves the last sighting or attempt back past the 5 minutes the sweep waits.
    private void passTheMergeRetryWait() {
        jdbcTemplate.update("UPDATE skills.agent_pull_requests SET merge_stuck_since = now() - interval '6 minutes' "
                + "WHERE id = ?", pullRequestId);
    }

    // What the pull request's row holds about its stuck head.
    private Map<String, Object> mergeRetry() {
        return jdbcTemplate.queryForMap("SELECT merge_stuck_head_sha, merge_stuck_since IS NOT NULL AS waiting, "
                + "merge_retry_count, merge_retry_open, merge_left_to_person FROM skills.agent_pull_requests "
                + "WHERE id = ?", pullRequestId);
    }

    /** Ends the build run, because an open run of the ticket holds back every ask for a review. */
    private void endBuildRun() {
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
    }

    /** Stores the build run's open pull request at the head, created the given minutes ago; returns the row's id. */
    private UUID insertPullRequest(int createdMinutesAgo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha,
                                                      created_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?,
                        now() - make_interval(mins => ?))
                RETURNING id
                """, UUID.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY,
                number, "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, HEAD_SHA, createdMinutesAgo);
    }

    /** Moves the moment Skills recorded the pull request, which the wait for its first head counts from. */
    private void setPullRequestCreatedMinutesAgo(int minutes) {
        jdbcTemplate.update("UPDATE skills.agent_pull_requests SET created_at = now() - make_interval(mins => ?) "
                + "WHERE id = ?", minutes, pullRequestId);
    }

    /** The pull request as GitHub shows it: open at the head, into the default branch, from the same repository. */
    private GithubPullRequestPayload openPullRequestAt(String authorLogin, String headSha) {
        return new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, authorLogin, "MEMBER",
                Instant.parse("2026-12-10T08:00:00Z"),
                "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, "claude/review", "main", headSha,
                APPROVAL_REPOSITORY, null, "main", NODE_ID, 10, 5, List.of());
    }

    /** The head last asked for and how often, as the pull request's row holds them. */
    private Map<String, Object> asks() {
        return jdbcTemplate.queryForMap("SELECT review_fired_head_sha, review_fire_count FROM skills.agent_pull_requests "
                + "WHERE id = ?", pullRequestId);
    }
}
