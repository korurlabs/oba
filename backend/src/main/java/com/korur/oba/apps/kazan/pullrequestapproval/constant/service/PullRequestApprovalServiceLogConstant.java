package com.korur.oba.apps.kazan.pullrequestapproval.constant.service;

/**
 * Log message constants for pull request approval service operations.
 */
public final class PullRequestApprovalServiceLogConstant {

    private PullRequestApprovalServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PULL_REQUEST_APPROVED = "Pull request approved: {}. Repository: {}, number: {}, headSha: {}, checkRunId: {}, warnings: {}";
    public static final String CHECK_RUN_REFUSED_APPROVAL_REMOVED = "GitHub did not create the approval check, so the approval is removed and can be given again: {}. Repository: {}, number: {}, headSha: {}";
    public static final String APPROVAL_REMOVAL_FAILED = "Removing the approval whose check could not be posted failed: {}";
    public static final String CHECK_RUN_REFUSED_APPROVAL_COMPLETED = "GitHub did not create the approval check, but another approval request completed the approval with its own check, so the approval stands: {}. Repository: {}, number: {}, headSha: {}, checkRunId: {}";
    public static final String CHECK_RUN_FOUND_AFTER_UNCLEAR_ANSWER = "GitHub gave no clear answer to the approval check post, but holds the check: approval {}, checkRunId: {}";
    public static final String CHECK_RUN_UNCLEAR_APPROVAL_PENDING = "GitHub gave no clear answer to the approval check post and holds no such check, so the approval stays pending until the head is approved again: {}. Repository: {}, number: {}, headSha: {}";
    public static final String CHECK_RUN_LOOKUP_FAILED_APPROVAL_PENDING = "Looking up the approval check after an unclear answer failed, so the approval stays pending until the head is approved again: {}. Repository: {}, number: {}, headSha: {}";
    public static final String PENDING_APPROVAL_CHECK_RUN_FOUND = "Completing the pending approval {} with the check an earlier attempt posted: checkRunId: {}";
    public static final String CHECK_RUN_FAILED_APPROVAL_KEPT = "Posting the check of the pending approval failed, so it stays pending until the head is approved again: {}. Repository: {}, number: {}, headSha: {}";
}
