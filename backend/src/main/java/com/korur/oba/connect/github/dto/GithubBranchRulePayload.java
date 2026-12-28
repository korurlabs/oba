package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * One active rule of a branch, read for its type and for what it requires of a pull request.
 *
 * Bigger picture:
 * A setting GitHub did not give reads as not set: false, or 0. A rule without a type stays in the list with a null
 * type, so the caller sees that the branch has a rule nobody can name.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 * @param type                         GitHub's name of the rule's type, such as "pull_request"; null when unknown
 * @param strictRequiredStatusChecks   whether a pull request must be up to date with the branch
 * @param requiredStatusCheckCount     how many checks must pass
 * @param requiredApprovingReviewCount how many approvals a pull request needs
 * @param dismissStaleReviewsOnPush    whether a push takes away the approvals given before it
 * @param requireLastPushApproval      whether someone other than the last pusher must approve that push
 */
public record GithubBranchRulePayload(
        String type,
        boolean strictRequiredStatusChecks,
        int requiredStatusCheckCount,
        int requiredApprovingReviewCount,
        boolean dismissStaleReviewsOnPush,
        boolean requireLastPushApproval
) {
}
