package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * A pull request review as GET /repos/{owner}/{repo}/pulls/{number}/reviews and the
 * pull_request_review webhook event carry it.
 *
 * @param id          the review id
 * @param user        the reviewer, null when the account was deleted
 * @param body        the review text, null when empty
 * @param state       "APPROVED", "CHANGES_REQUESTED", "COMMENTED", "DISMISSED" or "PENDING"
 * @param commitId    the commit the review was written on
 * @param htmlUrl     the review on github.com
 * @param submittedAt when it was submitted, null while pending
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiReview(
        @JsonProperty("id") long id,
        @JsonProperty("user") GithubApiUser user,
        @JsonProperty("body") String body,
        @JsonProperty("state") String state,
        @JsonProperty("commit_id") String commitId,
        @JsonProperty("html_url") String htmlUrl,
        @JsonProperty("submitted_at") Instant submittedAt
) {
}
