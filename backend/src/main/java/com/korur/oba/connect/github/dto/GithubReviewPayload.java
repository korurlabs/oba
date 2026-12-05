package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * One review of a pull request, from a webhook delivery or from the review list.
 *
 * @param id          the review id
 * @param authorLogin the reviewer's login, null when the account was deleted
 * @param authorType  the reviewer's account type, "User" or "Bot"; null when the account was deleted
 * @param state       GitHub's state, for example "APPROVED", "CHANGES_REQUESTED" or "COMMENTED"
 * @param body        the review text, null when empty
 * @param commitId    the commit the review was written on
 * @param htmlUrl     the review on github.com
 * @param submittedAt when it was submitted
 */
public record GithubReviewPayload(
        long id,
        String authorLogin,
        String authorType,
        String state,
        String body,
        String commitId,
        String htmlUrl,
        Instant submittedAt
) {
}
