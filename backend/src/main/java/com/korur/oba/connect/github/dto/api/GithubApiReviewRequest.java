package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The body of POST /repos/{owner}/{repo}/pulls/{number}/reviews for a review that is submitted at once
 * (https://docs.github.com/en/rest/pulls/reviews#create-a-review-for-a-pull-request).
 *
 * @param commitId the commit the review was written on
 * @param event    "APPROVE", "REQUEST_CHANGES" or "COMMENT"
 * @param body     the review text, Markdown
 */
public record GithubApiReviewRequest(
        @JsonProperty("commit_id") String commitId,
        @JsonProperty("event") String event,
        @JsonProperty("body") String body
) {
}
