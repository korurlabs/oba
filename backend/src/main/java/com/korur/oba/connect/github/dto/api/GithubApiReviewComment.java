package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * A comment on the diff of a pull request, as GET /repos/{owner}/{repo}/pulls/{number}/comments
 * and the pull_request_review_comment webhook event carry it.
 *
 * @param id                  the comment id
 * @param pullRequestReviewId the review the comment belongs to, null when it has none
 * @param inReplyToId         the comment this one answers, null for the first of a thread
 * @param user                the author, null when the account was deleted
 * @param body                the comment text
 * @param path                the file the comment is on
 * @param commitId            the commit the comment was written on
 * @param htmlUrl             the comment on github.com
 * @param createdAt           when it was written
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiReviewComment(
        @JsonProperty("id") long id,
        @JsonProperty("pull_request_review_id") Long pullRequestReviewId,
        @JsonProperty("in_reply_to_id") Long inReplyToId,
        @JsonProperty("user") GithubApiUser user,
        @JsonProperty("body") String body,
        @JsonProperty("path") String path,
        @JsonProperty("commit_id") String commitId,
        @JsonProperty("html_url") String htmlUrl,
        @JsonProperty("created_at") Instant createdAt
) {
}
