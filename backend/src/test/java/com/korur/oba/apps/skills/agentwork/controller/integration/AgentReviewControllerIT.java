package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubBranchRuleListPayload;
import com.korur.oba.connect.github.dto.GithubBranchRulePayload;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;

/**
 * The reviewer agent posts its review over HTTP with its machine token, and the backend posts it to GitHub as the
 * reviewer account only after every check passed. GitHub is played by the GitHub client spies: the tenant's
 * organization stands for the one that owns the GitHub integration, the pull request is stubbed and the reviewer
 * client's post is stubbed and counted. Every refusal is checked to post nothing. An approval of a pull request an
 * agent run opened reads the head Skills has not checked yet with the real pull request loop and the real database,
 * with GitHub's comparison stubbed on the approvals client spy, before it asks for auto-merge.
 */
class AgentReviewControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_REVIEWS = "/skills/delivery/agent-reviews";
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String OLDER_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";
    private static final String REVIEW_URL = "https://github.com/korurlabs/approval-it/pull/1#pullrequestreview-80";
    private static final String NODE_ID = "PR_kwDOAgentReview";
    private static final String SIZE_CHECK_NAME = "pr-size-limit";
    private static final long GITHUB_ACTIONS_APP_ID = 15368L;

    @Autowired
    private GithubClient githubClient;
    @Autowired
    private GithubReviewerClient githubReviewerClient;
    @Autowired
    private GithubApprovalsClient githubApprovalsClient;
    @Autowired
    private AgentReviewProperties agentReviewProperties;

    private UUID configuredAgentUserId;
    private List<String> configuredRepositories;
    private String reviewerAgentId;
    private String machineToken;
    private String memberLogin;
    private int number;

    @BeforeEach
    void setUpReviewer() throws Exception {
        reviewerAgentId = fireableAgent();
        machineToken = issueMachineToken(reviewerAgentId);
        number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        memberLogin = "owner-" + uniqueSuffix();
        jdbcTemplate.update("UPDATE shrine.organization_members SET github_login = ? WHERE id = ?", memberLogin,
                tenant.owner().getId());

        configuredAgentUserId = agentReviewProperties.getAgentUserId();
        configuredRepositories = agentReviewProperties.getRepositories();
        agentReviewProperties.setAgentUserId(UUID.fromString(reviewerAgentId));
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY));

        doReturn(true).when(githubReviewerClient).isTokenSet();
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        stubPullRequest(GithubPullRequestState.OPEN, memberLogin);
        doReturn(new GithubReviewPayload(80L, "reviewer-agent-1", "User", "APPROVED", "body", HEAD_SHA, REVIEW_URL,
                Instant.parse("2026-12-10T10:00:00Z")))
                .when(githubReviewerClient).createReview(any(), anyInt(), any(), any(), any());
    }

    @AfterEach
    void restoreReviewer() {
        agentReviewProperties.setAgentUserId(configuredAgentUserId);
        agentReviewProperties.setRepositories(configuredRepositories);
    }

    private void stubPullRequest(GithubPullRequestState state, String authorLogin) {
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", state, authorLogin, "MEMBER",
                Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number,
                "feat/x", "main", HEAD_SHA, APPROVAL_REPOSITORY, null, "main", null, null, null, List.of())))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
    }

    private String body(String event, String headSha) {
        return "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"number\":" + number + ",\"headSha\":\"" + headSha
                + "\",\"event\":\"" + event + "\",\"body\":\"src/App.java:3 looks right\"}";
    }

    // The branch rules as GitHub reports them, with an up-to-date branch required or not and every approval setting on.
    private void stubBranchRules(boolean upToDateBranchRequired) {
        doReturn(new GithubBranchRuleListPayload(List.of(
                new GithubBranchRulePayload(GithubConstant.BRANCH_RULE_TYPE_REQUIRED_STATUS_CHECKS,
                        upToDateBranchRequired, 1, 0, false, false),
                new GithubBranchRulePayload(GithubConstant.BRANCH_RULE_TYPE_PULL_REQUEST, false, 0, 1, true, true)),
                true)).when(githubReviewerClient).listBranchRules(APPROVAL_REPOSITORY, number, "main");
    }

    // Another agent's finished build run opened a small pull request whose head Skills read and did not flag, in a
    // repository listed with a folder, and the head changes only files inside that folder.
    private void aClearedAgentPullRequestInsideTheFolder() throws Exception {
        BuildRun build = queuedBuildRun(fireableAgent());
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        String url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        jdbcTemplate.update("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha,
                                                      author_login)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?, ?)
                """, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY, number, url,
                HEAD_SHA, memberLogin);
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY + ":apps/web"));
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, memberLogin,
                "MEMBER", Instant.parse("2026-12-10T08:00:00Z"), url, "claude/review", "main", HEAD_SHA,
                APPROVAL_REPOSITORY, null, "main", NODE_ID, 40, 10, List.of())))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("apps/web/page.tsx", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "refs/heads/main", HEAD_SHA);
        doReturn(new GithubCheckRunListPayload(List.of(), true)).when(githubReviewerClient)
                .listCheckRuns(APPROVAL_REPOSITORY, number, HEAD_SHA, SIZE_CHECK_NAME, GITHUB_ACTIONS_APP_ID);
    }

    private void assertNothingPosted() {
        verify(githubReviewerClient, never()).createReview(any(), anyInt(), any(), any(), any());
    }

    /** The reviewer agent's approval of a member's pull request is posted once and answered with GitHub's review. */
    @Test
    @DisplayName("The reviewer agent's approval of a member's pull request answers 201 with the posted review")
    void post_reviewerAgentApprovesMembersPullRequest_answers201WithTheReview() throws Exception {
        // Act: the reviewer agent's session posts an approval with its machine token.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.reviewId").value(80))
                .andExpect(jsonPath("$.data.state").value("APPROVED"))
                .andExpect(jsonPath("$.data.url").value(REVIEW_URL))
                .andExpect(jsonPath("$.data.autoMerge").value("NOT_REQUESTED"));

        // Assert: the review went to GitHub on the head, with the event and the text; no agent run opened the pull
        // request, so auto-merge was not asked for, and an auto-merge was never read, never turned off.
        verify(githubReviewerClient).createReview(APPROVAL_REPOSITORY, number, HEAD_SHA, "APPROVE",
                "src/App.java:3 looks right");
        verify(githubReviewerClient, never()).isAutoMergeOn(any(), anyInt());
        verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
    }

    /** No other agent may speak for the reviewer account. */
    @Test
    @DisplayName("Another agent's machine token is refused with 403 SKL_AGW_045 and nothing is posted")
    void post_anotherAgent_answers403AndPostsNothing() throws Exception {
        // Arrange: a second agent of the organization with its own machine token.
        String otherToken = issueMachineToken(fireableAgent());

        // Act and Assert: the other agent is refused.
        mockMvc.perform(asAgent(otherToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
        assertNothingPosted();
    }

    /** A person's machine token does not make the person the reviewer agent. */
    @Test
    @DisplayName("A person's machine token is refused with 403 SKL_AGW_045 and nothing is posted")
    void post_person_answers403AndPostsNothing() throws Exception {
        // Arrange: a machine token of a person of the organization.
        String personToken = issueMachineToken(personId());

        // Act and Assert: the person is refused.
        mockMvc.perform(asAgent(personToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
        assertNothingPosted();
    }

    /** The reviewer agent's own agent token opens no machine route, so it cannot post. */
    @Test
    @DisplayName("The reviewer agent's agent token is refused with 401 SKL_SEC_003 and nothing is posted")
    void post_agentToken_answers401AndPostsNothing() throws Exception {
        // Arrange: the agent token of the reviewer agent itself.
        String agentToken = issueToken(tenant, reviewerAgentId);

        // Act and Assert: only a machine token opens the route.
        mockMvc.perform(asAgent(agentToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
        assertNothingPosted();
    }

    /** A head that is no full lower-case SHA is refused before any check. */
    @Test
    @DisplayName("A head that is no full SHA answers 422 GEN_VAL_001 and nothing is posted")
    void post_shortHeadSha_answers422AndPostsNothing() throws Exception {
        // Act and Assert: a short SHA is refused by the request's validation.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", "abc123")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        assertNothingPosted();
    }

    /** A missing event is refused by the request's validation; an unknown event cannot be read at all. */
    @Test
    @DisplayName("A missing event answers 422 GEN_VAL_001, an unknown event 400 GEN_API_001, and nothing is posted")
    void post_missingOrUnknownEvent_isRefusedAndPostsNothing() throws Exception {
        // Act and Assert: a body without an event fails validation.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), "{\"repository\":\"" + APPROVAL_REPOSITORY
                        + "\",\"number\":" + number + ",\"headSha\":\"" + HEAD_SHA + "\",\"body\":\"text\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        // Act and Assert: an event GitHub does not have cannot be read.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("MERGE", HEAD_SHA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        assertNothingPosted();
    }

    /** Every agent review is a verdict, so GitHub's comment event is no event the reviewer agent may post. */
    @Test
    @DisplayName("A comment, which gives no verdict, answers 400 GEN_API_001 and nothing is posted")
    void post_comment_answers400AndPostsNothing() throws Exception {
        // Act and Assert: the comment event cannot be read into a verdict.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("COMMENT", HEAD_SHA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        assertNothingPosted();
    }

    /** A push after the agent read the pull request makes a head it did not review. */
    @Test
    @DisplayName("A moved head answers 409 SKL_AGW_049 naming both commits and nothing is posted")
    void post_headMoved_answers409AndPostsNothing() throws Exception {
        // Act and Assert: the review names an older head than GitHub reports.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", OLDER_HEAD_SHA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_049"))
                .andExpect(jsonPath("$.error.errorValues.headSha").value(OLDER_HEAD_SHA))
                .andExpect(jsonPath("$.error.errorValues.currentHeadSha").value(HEAD_SHA));
        assertNothingPosted();
    }

    /** A review is public text in the reviewer account's name, so an outsider's pull request gets none of any kind. */
    @ParameterizedTest(name = "{0}")
    @EnumSource(AgentReviewEvent.class)
    @DisplayName("A review of a pull request whose author is no member answers 403 SKL_AGW_048 and nothing is posted")
    void post_reviewOfOutsidersPullRequest_answers403AndPostsNothing(AgentReviewEvent event) throws Exception {
        // Arrange: the pull request was opened by a login no membership holds.
        stubPullRequest(GithubPullRequestState.OPEN, "outsider-" + uniqueSuffix());

        // Act and Assert: the review is refused, whatever its event.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body(event.name(), HEAD_SHA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_048"));
        assertNothingPosted();
    }

    /** A person decides a change that leaves the folder, also when another file of it lies inside. */
    @Test
    @DisplayName("A file outside the folder of the review list's entry answers 422 SKL_AGW_051 and nothing is posted")
    void post_folderEntryWithAFileOutside_answersTheRefusalAndPostsNothing() throws Exception {
        // Arrange: the review list limits the agent to one folder, and the head changes a file in it and one outside.
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY + ":apps/web"));
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("apps/web/page.tsx", null, "modified"),
                        new GithubPullRequestFilePayload("backend/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "refs/heads/main", HEAD_SHA);

        // Act and Assert: the approval is refused after the files of this head were read.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_051"));
        verify(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "refs/heads/main", HEAD_SHA);
        assertNothingPosted();
    }

    /** The branch rules stop a head that is behind or was not reviewed, so no person is needed inside the folder. */
    @Test
    @DisplayName("The approval of an agent run's pull request inside the folder turns on auto-merge when the branch "
            + "rules are sufficient")
    void post_folderEntryWithSufficientBranchRules_enablesAutoMerge() throws Exception {
        // Arrange: a cleared pull request inside the folder, and branch rules that meet every condition.
        aClearedAgentPullRequestInsideTheFolder();
        stubBranchRules(true);
        doNothing().when(githubReviewerClient).enableAutoMerge(any(), anyInt(), any(), any());

        // Act: the reviewer agent's session posts its approval of that head.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("ENABLED"));

        // Assert: auto-merge was asked for once, on the approved head.
        verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
    }

    /** Without a rule for an up-to-date branch, a head that falls behind could merge, so a person merges. */
    @Test
    @DisplayName("The approval of an agent run's pull request inside the folder is posted without auto-merge when the "
            + "branch rules do not require an up-to-date branch")
    void post_folderEntryWithInsufficientBranchRules_postsWithoutAutoMerge() throws Exception {
        // Arrange: a cleared pull request inside the folder, branch rules that are not strict, and auto-merge off.
        aClearedAgentPullRequestInsideTheFolder();
        stubBranchRules(false);
        doReturn(false).when(githubReviewerClient).isAutoMergeOn(APPROVAL_REPOSITORY, number);

        // Act: the reviewer agent's session posts its approval of that head.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("NOT_REQUESTED"));

        // Assert: the approval was posted, and auto-merge was not asked for.
        verify(githubReviewerClient).createReview(APPROVAL_REPOSITORY, number, HEAD_SHA, "APPROVE",
                "src/App.java:3 looks right");
        verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
    }

    /**
     * A build run links its pull request with the head it finished on recorded as not checked, and only a read of
     * that head on GitHub clears the record. The approval reads it before it judges the pull request, so an approval
     * that comes before the sweep still hands the pull request to GitHub's auto-merge.
     */
    @Test
    @DisplayName("The approval of an agent run's pull request whose finish head was not read yet reads that head and "
            + "turns on auto-merge for the approved head")
    void post_approvalOfAgentPullRequestWithItsFinishHeadNotRead_readsTheHeadAndEnablesAutoMerge() throws Exception {
        // Arrange: another agent's build run finished and linked the pull request as the finish links it, at the head
        // it finished on, which Skills has not read yet.
        BuildRun build = queuedBuildRun(fireableAgent());
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        String url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        UUID pullRequestId = jdbcTemplate.queryForObject("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha,
                                                      not_checked_head_sha, author_login)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?, ?, ?)
                RETURNING id
                """, UUID.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY,
                number, url, HEAD_SHA, HEAD_SHA, memberLogin);
        // GitHub shows the pull request open at that head, small, into the default branch; the head changes one
        // application file and no agent configuration, and no workflow ran on it yet.
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, memberLogin,
                "MEMBER", Instant.parse("2026-12-10T08:00:00Z"), url, "claude/review", "main", HEAD_SHA,
                APPROVAL_REPOSITORY, null, "main", NODE_ID, 40, 10, List.of())))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("src/main/java/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(APPROVAL_REPOSITORY, "main", HEAD_SHA);
        doReturn(List.of()).when(githubClient).listWorkflowRuns(APPROVAL_REPOSITORY, HEAD_SHA);
        // The repository has no size check of its own, so GitHub's count of 50 lines decides.
        doReturn(new GithubCheckRunListPayload(List.of(), true)).when(githubReviewerClient)
                .listCheckRuns(APPROVAL_REPOSITORY, number, HEAD_SHA, SIZE_CHECK_NAME,
                        GITHUB_ACTIONS_APP_ID);
        doNothing().when(githubReviewerClient).enableAutoMerge(any(), anyInt(), any(), any());

        // Act: the reviewer agent's session posts its approval of that head.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("ENABLED"));

        // Assert: the head was read and its record cleared, and auto-merge was asked for on the approved head.
        assertNull(jdbcTemplate.queryForObject(
                "SELECT not_checked_head_sha FROM skills.agent_pull_requests WHERE id = ?", String.class,
                pullRequestId));
        verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
    }

    /**
     * The repository's size check leaves tests and generated files out, so an agent's pull request it passed merges
     * without a person even when GitHub's total of every file is over the line limit.
     */
    @Test
    @DisplayName("The approval of an agent run's pull request whose size check passed turns on auto-merge, with 811 "
            + "lines in GitHub's count")
    void post_approvalOfAgentPullRequestWhoseSizeCheckPassed_enablesAutoMergeAboveGithubsLineLimit() throws Exception {
        // Arrange: another agent's build run finished and linked the pull request at a head Skills already read and
        // did not flag.
        BuildRun build = queuedBuildRun(fireableAgent());
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        String url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        jdbcTemplate.update("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha,
                                                      author_login)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?, ?)
                """, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY, number, url,
                HEAD_SHA, memberLogin);
        // GitHub shows the pull request open at that head into the default branch with 811 added lines, tests
        // included, and the repository's size check, which leaves tests out, passed on that head after a newer run
        // cancelled an older one.
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, memberLogin,
                "MEMBER", Instant.parse("2026-12-10T08:00:00Z"), url, "claude/review", "main", HEAD_SHA,
                APPROVAL_REPOSITORY, null, "main", NODE_ID, 811, 0, List.of())))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
        doReturn(new GithubCheckRunListPayload(List.of(new GithubCheckRunPayload("success"),
                new GithubCheckRunPayload("cancelled")), true))
                .when(githubReviewerClient).listCheckRuns(APPROVAL_REPOSITORY, number, HEAD_SHA, SIZE_CHECK_NAME,
                        GITHUB_ACTIONS_APP_ID);
        doNothing().when(githubReviewerClient).enableAutoMerge(any(), anyInt(), any(), any());

        // Act: the reviewer agent's session posts its approval of that head.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("ENABLED"));

        // Assert: auto-merge was asked for on the approved head.
        verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
    }

    // An auto-merge turned on earlier stays on across pushes, so an approval of a flagged head would let it merge
    // without a person unless it is turned off before the approval is posted.
    @Test
    @DisplayName("The approval of a flagged agent run's pull request with auto-merge on turns auto-merge off before "
            + "it posts the review")
    void post_approvalOfFlaggedAgentPullRequestWithAutoMergeOn_turnsAutoMergeOff() throws Exception {
        // Arrange: another agent's build run finished and linked the pull request at a head Skills read, and that head
        // reached it by a push Skills did not allow.
        BuildRun build = queuedBuildRun(fireableAgent());
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        String url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        jdbcTemplate.update("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha,
                                                      unchecked_push_head_sha, author_login)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?, ?, ?)
                """, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY, number, url,
                HEAD_SHA, HEAD_SHA, memberLogin);
        // GitHub shows the pull request open at that head, small, into the default branch, without a size check, and
        // with auto-merge on, so only the flag keeps it from being cleared.
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, memberLogin,
                "MEMBER", Instant.parse("2026-12-10T08:00:00Z"), url, "claude/review", "main", HEAD_SHA,
                APPROVAL_REPOSITORY, null, "main", NODE_ID, 40, 10, List.of())))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
        doReturn(new GithubCheckRunListPayload(List.of(), true)).when(githubReviewerClient)
                .listCheckRuns(APPROVAL_REPOSITORY, number, HEAD_SHA, SIZE_CHECK_NAME,
                        GITHUB_ACTIONS_APP_ID);
        doReturn(true).when(githubReviewerClient).isAutoMergeOn(APPROVAL_REPOSITORY, number);
        doNothing().when(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);

        // Act: the reviewer agent's session posts its approval of that head.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("NOT_REQUESTED"));

        // Assert: auto-merge was turned off before the review was posted and was not turned on again.
        InOrder order = inOrder(githubReviewerClient);
        order.verify(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
        order.verify(githubReviewerClient).createReview(APPROVAL_REPOSITORY, number, HEAD_SHA, "APPROVE",
                "src/App.java:3 looks right");
        verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
    }

    // The row of a build run's pull request at the reviewed head, which Skills read and did not flag.
    private UUID linkedPullRequest(BuildRun build) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, head_sha,
                                                      author_login)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?, ?)
                RETURNING id
                """, UUID.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY,
                number, "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, HEAD_SHA, memberLogin);
    }

    private void assertVerdictStored(UUID pullRequestId, String reviewedHeadSha, String changesRequestedUrl) {
        Map<String, Object> verdict = jdbcTemplate.queryForMap("SELECT reviewed_head_sha, changes_requested_url "
                + "FROM skills.agent_pull_requests WHERE id = ?", pullRequestId);
        assertEquals(reviewedHeadSha, verdict.get("reviewed_head_sha"));
        assertEquals(changesRequestedUrl, verdict.get("changes_requested_url"));
    }

    // The open run can still push commits the reviewer agent has not read.
    @Test
    @DisplayName("The approval of an agent run's pull request while a build is queued answers 409 SKL_AGW_016, posts "
            + "nothing and stores no verdict")
    void post_approvalWhileABuildIsQueued_answers409AndPostsNothing() throws Exception {
        // Arrange: a build run of the pull request's ticket is queued, and auto-merge is off.
        UUID pullRequestId = linkedPullRequest(queuedBuildRun(fireableAgent()));
        doReturn(false).when(githubReviewerClient).isAutoMergeOn(APPROVAL_REPOSITORY, number);

        // Act and Assert: the approval is refused, and neither GitHub nor the row holds a verdict.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_016"));
        assertNothingPosted();
        assertVerdictStored(pullRequestId, null, null);
    }

    // A request for changes stands until a later approval answers it.
    @Test
    @DisplayName("A request for changes stores its link and turns auto-merge off, and a later approval clears the "
            + "link and turns auto-merge on")
    void post_requestForChangesThenApproval_storesAndClearsTheLink() throws Exception {
        // Arrange: another agent's build run finished, and its pull request is small, without a size check, and has
        // auto-merge on.
        BuildRun build = queuedBuildRun(fireableAgent());
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        UUID pullRequestId = linkedPullRequest(build);
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, memberLogin,
                "MEMBER", Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/" + APPROVAL_REPOSITORY + "/pull/"
                + number, "claude/review", "main", HEAD_SHA, APPROVAL_REPOSITORY, null, "main", NODE_ID, 40, 10,
                List.of()))).when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
        doReturn(new GithubCheckRunListPayload(List.of(), true)).when(githubReviewerClient)
                .listCheckRuns(APPROVAL_REPOSITORY, number, HEAD_SHA, SIZE_CHECK_NAME, GITHUB_ACTIONS_APP_ID);
        doReturn(true).when(githubReviewerClient).isAutoMergeOn(APPROVAL_REPOSITORY, number);
        doNothing().when(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
        doNothing().when(githubReviewerClient).enableAutoMerge(any(), anyInt(), any(), any());

        // Act and Assert: the request for changes is stored with its link, and auto-merge goes off.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("NOT_REQUESTED"));
        assertVerdictStored(pullRequestId, HEAD_SHA, REVIEW_URL);
        verify(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);

        // Act and Assert: the later approval clears the link, and auto-merge is turned on and left on.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.autoMerge").value("ENABLED"));
        assertVerdictStored(pullRequestId, HEAD_SHA, null);
        verify(githubReviewerClient).enableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID, HEAD_SHA);
        verify(githubReviewerClient).disableAutoMerge(APPROVAL_REPOSITORY, number, NODE_ID);
    }
}
