package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The variables of the enablePullRequestAutoMerge mutation that
 * {@link com.korur.oba.connect.github.dto.api.GithubApiAutoMergeRequest} carries, named as the mutation's input
 * names them.
 *
 * @param pullRequestId   GitHub's global node ID of the pull request
 * @param expectedHeadOid the commit GitHub expects as the pull request's head: the approved one
 */
public record GithubApiAutoMergeVariables(
        @JsonProperty("pullRequestId") String pullRequestId,
        @JsonProperty("expectedHeadOid") String expectedHeadOid
) {
}
