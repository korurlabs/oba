package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * One comment on the conversation of a pull request, from a webhook delivery or from the comment list.
 *
 * @param id          the comment id
 * @param authorLogin the author's login, null when the account was deleted
 * @param authorType  the author's account type, "User" or "Bot"; null when the account was deleted
 * @param body        the comment text
 * @param htmlUrl     the comment on github.com
 * @param createdAt   when it was written
 */
public record GithubIssueCommentPayload(
        long id,
        String authorLogin,
        String authorType,
        String body,
        String htmlUrl,
        Instant createdAt
) {
}
