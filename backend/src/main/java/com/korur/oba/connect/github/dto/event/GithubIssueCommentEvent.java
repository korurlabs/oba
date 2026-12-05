package com.korur.oba.connect.github.dto.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;

/**
 * A comment on the conversation of a pull request was created, edited or deleted (issue_comment). A
 * comment on an issue that is no pull request raises no event.
 *
 * @param context           the delivery
 * @param pullRequestNumber the pull request number
 * @param comment           the comment
 */
public record GithubIssueCommentEvent(
        GithubDeliveryContext context,
        int pullRequestNumber,
        GithubIssueCommentPayload comment
) {
}
