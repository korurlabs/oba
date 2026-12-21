package com.korur.oba.apps.kazan.pullrequestapproval.mock_data;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Builders for the pull requests, commits and reviews the pull request approval tests use. The
 * pull request is opened by AUTHOR_LOGIN, its one commit is by COMMIT_LOGIN, and nobody pushed.
 */
public final class PullRequestApprovalMocks {

    public static final String REPOSITORY_FULL_NAME = "korurlabs/sandbox";
    public static final int NUMBER = 42;
    public static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    public static final String OTHER_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";
    public static final String COMMIT_SHA = "fedcba9876543210fedcba9876543210fedcba98";
    public static final String AUTHOR_LOGIN = "pr-author";
    public static final String COMMIT_LOGIN = "commit-author";
    public static final String PUSHER_LOGIN = "late-pusher";
    public static final String APPROVER_LOGIN = "Reviewer-One";

    private PullRequestApprovalMocks() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static User user(String firstName, String lastName) {
        return ChatMocks.user(firstName, lastName);
    }

    public static GithubPullRequestPayload pullRequest(String authorLogin, String headSha) {
        return new GithubPullRequestPayload(NUMBER, "Sidebar refactor", GithubPullRequestState.OPEN, authorLogin,
                "MEMBER", Instant.parse("2026-11-30T08:00:00Z"),
                "https://github.com/" + REPOSITORY_FULL_NAME + "/pull/" + NUMBER, "feature/sidebar", "main",
                headSha, REPOSITORY_FULL_NAME, null, "main", null, null, null, List.of());
    }

    public static GithubCommitListPayload commits(String... authorLogins) {
        List<GithubCommitPayload> commits = new ArrayList<>();
        for (String authorLogin : authorLogins) {
            commits.add(new GithubCommitPayload(COMMIT_SHA, authorLogin, "Change"));
        }
        return new GithubCommitListPayload(commits, true);
    }

    /**
     * A review of a pull request nobody pushed to, with one commit, no warnings, no run and no approval.
     */
    public static PullRequestApprovalReview review() {
        return review(pullRequest(AUTHOR_LOGIN, HEAD_SHA), commits(COMMIT_LOGIN), List.of(), null, null);
    }

    public static PullRequestApprovalReview review(GithubPullRequestPayload pullRequest,
                                                   GithubCommitListPayload commits, List<String> pusherLogins,
                                                   PullRequestRunLink runLink, PullRequestApproval approval) {
        List<String> commitAuthorLogins = new ArrayList<>();
        for (GithubCommitPayload commit : commits.commits()) {
            if (commit.authorLogin() != null && !commitAuthorLogins.contains(commit.authorLogin())) {
                commitAuthorLogins.add(commit.authorLogin());
            }
        }
        return new PullRequestApprovalReview(REPOSITORY_FULL_NAME, pullRequest, commits, commitAuthorLogins,
                pusherLogins, List.of(), true, runLink, approval);
    }

    public static PullRequestApproval approval(UUID organizationId, User approver) {
        PullRequestApproval approval = PullRequestApproval.builder()
                .organizationId(organizationId)
                .repositoryFullName(REPOSITORY_FULL_NAME)
                .number(NUMBER)
                .headSha(HEAD_SHA)
                .checkRunId(4012345678L)
                .warnings(new String[0])
                .approvedAt(Instant.parse("2026-11-30T09:00:00Z"))
                .approvedBy(approver)
                .build();
        approval.setId(UUID.randomUUID());
        return approval;
    }

    /**
     * An approval stored without a check run, as one is left when GitHub's answer to the check post
     * stayed unclear and the check was not found.
     */
    public static PullRequestApproval pendingApproval(UUID organizationId, User approver) {
        PullRequestApproval approval = approval(organizationId, approver);
        approval.setCheckRunId(null);
        return approval;
    }

    /**
     * A review of the default pull request whose head holds the given approval.
     */
    public static PullRequestApprovalReview reviewWithApproval(PullRequestApproval approval) {
        return review(pullRequest(AUTHOR_LOGIN, HEAD_SHA), commits(COMMIT_LOGIN), List.of(), null, approval);
    }
}
