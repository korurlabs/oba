package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A pull request a workflow run belongs to. GitHub lists only pull requests of the
 * repository itself, so the list is empty for a run on a fork's branch.
 *
 * @param number the pull request number
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiWorkflowRunPullRequest(
        @JsonProperty("number") int number
) {
}
