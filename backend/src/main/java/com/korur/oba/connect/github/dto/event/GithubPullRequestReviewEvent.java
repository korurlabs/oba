package com.korur.oba.connect.github.dto.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.github.dto.GithubReviewPayload;

/**
 * A review of a pull request was submitted, edited or dismissed (pull_request_review).
 *
 * @param context           the delivery
 * @param pullRequestNumber the pull request number
 * @param headSha           the pull request's head commit
 * @param review            the review
 */
public record GithubPullRequestReviewEvent(
        GithubDeliveryContext context,
        int pullRequestNumber,
        String headSha,
        GithubReviewPayload review
) {
}
