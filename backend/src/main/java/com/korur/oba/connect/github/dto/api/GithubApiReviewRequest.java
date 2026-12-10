package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The body {@link com.korur.oba.connect.github.client.GithubReviewerClient} sends to create a pull request
 * review: POST /repos/{owner}/{repo}/pulls/{number}/reviews for a review that is submitted at once
 * (https://docs.github.com/en/rest/pulls/reviews#create-a-review-for-a-pull-request). It is a create, never an
 * update: with the event set, GitHub submits the review at once, and this call cannot change it afterwards.
 *
 * It is not one of oba's request or response DTOs, so the DTO naming convention's names, such as
 * {Entity}CreateRequest, do not fit it. Like every record in this package, it carries the GithubApi prefix because
 * it mirrors GitHub's own JSON, with GitHub's field names, and it never leaves the connector.
 *
 * @param commitId the commit the review was written on
 * @param event    "APPROVE" or "REQUEST_CHANGES"; oba never sends GitHub's third event, "COMMENT"
 * @param body     the review text, Markdown
 */
public record GithubApiReviewRequest(
        @JsonProperty("commit_id") String commitId,
        @JsonProperty("event") String event,
        @JsonProperty("body") String body
) {
}
