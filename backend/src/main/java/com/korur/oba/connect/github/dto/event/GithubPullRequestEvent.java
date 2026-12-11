package com.korur.oba.connect.github.dto.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * A pull request was opened, pushed to, closed, reopened or otherwise changed (pull_request).
 *
 * @param context       the delivery
 * @param number        the pull request number
 * @param headSha       the head commit after the change
 * @param headRef       the branch with the changes
 * @param baseRef       the branch it merges into
 * @param authorLogin   the login of the account that opened it
 * @param merged        true when it was merged; set on the "closed" action of a merge
 * @param before        the head commit before a push; set on the "synchronize" action only
 * @param defaultBranch the repository's default branch, from pull_request.base.repo.default_branch, which
 *                      GitHub's webhook schema requires; null when a delivery leaves it out
 * @param draft         whether the pull request is a draft, from pull_request.draft; null when a delivery leaves
 *                      it out
 * @param authorAssociation how the account that opened it relates to the repository, as GitHub names it in
 *                      pull_request.author_association, such as "MEMBER" or "NONE"; null when a delivery leaves it
 *                      out
 * @param headRepository the repository the head branch lives in, as "owner/name", from
 *                      pull_request.head.repo.full_name; another repository than the base for a pull request from a
 *                      fork, and null when the fork was deleted
 */
public record GithubPullRequestEvent(
        GithubDeliveryContext context,
        int number,
        String headSha,
        String headRef,
        String baseRef,
        String authorLogin,
        boolean merged,
        String before,
        String defaultBranch,
        Boolean draft,
        String authorAssociation,
        String headRepository
) {
}
