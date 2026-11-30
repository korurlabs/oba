package com.korur.oba.apps.kazan.agentrun.mock_data;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;

/**
 * Test data for the loop on the pull requests of agent runs.
 */
public final class AgentPullRequestMocks {

    public static final String REPOSITORY = "korurlabs/loop-it";
    public static final String HEAD_BRANCH = "feat/loop";
    public static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    public static final String OTHER_SHA = "fedcba9876543210fedcba9876543210fedcba98";
    public static final String MARKER = "<!-- kaya-agent:4f1c2c1e-0000-4000-8000-000000000001 -->";
    public static final Instant AT = Instant.parse("2026-11-30T10:00:00Z");

    private AgentPullRequestMocks() {
    }

    /**
     * A run of the pull request's own branch in its own repository.
     */
    public static GithubWorkflowRunPayload workflowRun(String headSha, String status, String conclusion) {
        return workflowRun(headSha, status, conclusion, REPOSITORY, HEAD_BRANCH);
    }

    /**
     * A run on the given branch of the given head repository, for a fork or another branch.
     */
    public static GithubWorkflowRunPayload workflowRun(String headSha, String status, String conclusion,
                                                       String headRepositoryFullName, String headBranch) {
        return new GithubWorkflowRunPayload(1L, "CI", ".github/workflows/ci.yml", "pull_request", status, conclusion,
                headSha, headBranch, headRepositoryFullName, 1, List.of(7),
                "https://github.com/" + REPOSITORY + "/actions/runs/1", AT, AT);
    }

    public static GithubReviewPayload review(String state, String body, String authorType) {
        return new GithubReviewPayload(11L, "reviewer-one", authorType, state, body, HEAD_SHA,
                "https://github.com/" + REPOSITORY + "/pull/7#review-11", AT);
    }

    public static GithubReviewCommentPayload reviewComment(String body, String authorType) {
        return new GithubReviewCommentPayload(12L, 11L, null, "reviewer-one", authorType, body, "src/menu.ts", HEAD_SHA,
                "https://github.com/" + REPOSITORY + "/pull/7#discussion_r12", AT);
    }

    public static GithubIssueCommentPayload issueComment(String login, String body, String authorType) {
        return new GithubIssueCommentPayload(13L, login, authorType, body,
                "https://github.com/" + REPOSITORY + "/pull/7#issuecomment-13", AT);
    }

    /**
     * An OPEN pull request with a known head, pushed ten minutes before {@link #AT}, opened by the
     * given run.
     */
    public static AgentPullRequest openPullRequest(UUID organizationId, UUID ticketId, UUID openingRunId) {
        return AgentPullRequest.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .planId(UUID.randomUUID())
                .agentRunId(openingRunId)
                .repositoryFullName(REPOSITORY)
                .number(7)
                .url("https://github.com/" + REPOSITORY + "/pull/7")
                .headBranch(HEAD_BRANCH)
                .headSha(HEAD_SHA)
                .headPushedAt(AT.minusSeconds(600))
                .createdAt(AT.minusSeconds(3600))
                .build();
    }

    /**
     * A run of the agent on the ticket in the given state.
     */
    public static AgentRun run(UUID organizationId, UUID ticketId, UUID agentUserId, AgentRunKind kind,
                               AgentRunState state) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentUserId)
                .agentOwnerUserId(UUID.randomUUID())
                .kind(kind)
                .state(state)
                .build();
    }

    public static GithubDeliveryContext context(UUID organizationId, String action) {
        return new GithubDeliveryContext(organizationId, UUID.randomUUID().toString(), action, REPOSITORY, "ada-dev",
                "User");
    }
}
