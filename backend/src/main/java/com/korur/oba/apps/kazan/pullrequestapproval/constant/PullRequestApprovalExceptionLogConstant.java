package com.korur.oba.apps.kazan.pullrequestapproval.constant;

/**
 * Log messages for the refusals of a pull request approval.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestApprovalExceptionLogConstant {

    private PullRequestApprovalExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for when the organization may not use the GitHub integration.
     */
    public static final String GITHUB_NOT_CONFIGURED = "GitHub is not configured for organization: {}";

    /**
     * Log message for when the approver's membership holds no GitHub login.
     */
    public static final String APPROVER_WITHOUT_GITHUB_LOGIN = "Pull request approval refused, no GitHub login on the membership: organizationId={}, userId={}";

    /**
     * Log message for when the repository is not in the approval list.
     */
    public static final String REPOSITORY_NOT_LISTED = "Pull request approval refused, repository not in the approval list: {}";

    /**
     * Log message for when GitHub has no such pull request.
     */
    public static final String GITHUB_PULL_REQUEST_NOT_FOUND = "GitHub pull request not found: repository={}, number={}";

    /**
     * Log message for when the request names a commit that is no longer the head.
     */
    public static final String HEAD_MOVED = "Pull request approval refused, head moved: repository={}, number={}, headSha={}, currentHeadSha={}";

    /**
     * Log message for when GitHub lists only part of the commits.
     */
    public static final String COMMITS_INCOMPLETE = "Pull request approval refused, more commits than GitHub lists: repository={}, number={}";

    /**
     * Log message for when a commit's author has no GitHub login.
     */
    public static final String COMMIT_WITHOUT_LOGIN = "Pull request approval refused, commit without a GitHub author: repository={}, number={}, commitSha={}";

    /**
     * Log message for when the approver opened, pushed to or wrote the pull
     * request, or owns the agent that opened it.
     */
    public static final String APPROVER_REFUSED = "Pull request approval refused: reason={}, repository={}, number={}, userId={}";

    /**
     * Log message for when the head is approved already.
     */
    public static final String ALREADY_APPROVED = "Pull request approval refused, head approved already: repository={}, number={}, headSha={}";

    /**
     * Log message for when the approvals App has no credentials, so no check can be posted.
     */
    public static final String APPROVALS_APP_NOT_CONFIGURED = "Pull request approval refused, the approvals App is not configured: repository={}, number={}";

    /**
     * Log message for when a parallel approval of the same head was stored first and GitHub holds its check.
     */
    public static final String APPROVED_IN_PARALLEL = "Pull request approval refused, the head was approved in parallel: repository={}, number={}, headSha={}";

    /**
     * Log message for when a parallel approval of the same head was stored first and is still pending.
     */
    public static final String PARALLEL_APPROVAL_PENDING = "Pull request approval refused until a retry, a parallel approval of the head is still being completed: repository={}, number={}, headSha={}, approvalId={}";

    /**
     * Log message for when a parallel approval of the same head was stored first and removed again.
     */
    public static final String PARALLEL_APPROVAL_REMOVED = "Pull request approval refused until a retry, a parallel approval of the head was removed again: repository={}, number={}, headSha={}";
}
