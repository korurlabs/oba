package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * One comment on the diff of a pull request, from a webhook delivery or from the comment list.
 *
 * @param id          the comment id
 * @param reviewId    the review it belongs to, null when it has none
 * @param inReplyToId the comment it answers, null for the first of a thread
 * @param authorLogin the author's login, null when the account was deleted
 * @param authorType  the author's account type, "User" or "Bot"; null when the account was deleted
 * @param body        the comment text
 * @param path        the file the comment is on
 * @param commitId    the commit it was written on
 * @param htmlUrl     the comment on github.com
 * @param createdAt   when it was written
 */
public record GithubReviewCommentPayload(
        long id,
        Long reviewId,
        Long inReplyToId,
        String authorLogin,
        String authorType,
        String body,
        String path,
        String commitId,
        String htmlUrl,
        Instant createdAt
) {
}
