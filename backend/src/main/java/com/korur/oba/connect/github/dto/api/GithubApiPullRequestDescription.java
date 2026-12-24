package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The description of a pull request: the only field {@link com.korur.oba.connect.github.client.GithubReviewerClient}
 * reads from GET /repos/{owner}/{repo}/pulls/{number}, and the only field it sends to PATCH on the same address
 * (https://docs.github.com/en/rest/pulls/pulls#update-a-pull-request). An edit that sends only the description
 * leaves the title, the state and the base branch as they are.
 *
 * Like every record in this package, it carries the GithubApi prefix because it mirrors GitHub's own JSON, with
 * GitHub's field names, and it never leaves the connector.
 *
 * @param body the description, Markdown; null when the pull request has none
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiPullRequestDescription(
        @JsonProperty("body") String body
) {
}
