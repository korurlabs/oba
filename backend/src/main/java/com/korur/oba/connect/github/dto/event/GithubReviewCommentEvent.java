package com.korur.oba.connect.github.dto.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;

/**
 * A comment on the diff of a pull request was created, edited or deleted (pull_request_review_comment).
 *
 * @param context           the delivery
 * @param pullRequestNumber the pull request number
 * @param headSha           the pull request's head commit
 * @param comment           the comment
 */
public record GithubReviewCommentEvent(
        GithubDeliveryContext context,
        int pullRequestNumber,
        String headSha,
        GithubReviewCommentPayload comment
) {
}
