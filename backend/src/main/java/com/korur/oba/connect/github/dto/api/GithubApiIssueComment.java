package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * A comment on the conversation of an issue or pull request, as
 * GET /repos/{owner}/{repo}/issues/{number}/comments and the issue_comment webhook event carry it.
 *
 * @param id        the comment id
 * @param user      the author, null when the account was deleted
 * @param body      the comment text
 * @param htmlUrl   the comment on github.com
 * @param createdAt when it was written
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiIssueComment(
        @JsonProperty("id") long id,
        @JsonProperty("user") GithubApiUser user,
        @JsonProperty("body") String body,
        @JsonProperty("html_url") String htmlUrl,
        @JsonProperty("created_at") Instant createdAt
) {
}
