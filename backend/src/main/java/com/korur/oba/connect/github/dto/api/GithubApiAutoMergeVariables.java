package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The variables of the enablePullRequestAutoMerge or disablePullRequestAutoMerge mutation that
 * {@link com.korur.oba.connect.github.dto.api.GithubApiAutoMergeRequest} carries, named as the mutation's input
 * names them, or of its merge state query. Turning auto-merge off and reading name no head, so the field is left
 * out of the JSON when it is null, and no undeclared variable is sent.
 *
 * @param pullRequestId   GitHub's global node ID of the pull request
 * @param expectedHeadOid the commit GitHub expects as the pull request's head when auto-merge is turned on:
 *                        the approved one; null when auto-merge is turned off or the merge state is read
 */
public record GithubApiAutoMergeVariables(
        @JsonProperty("pullRequestId") String pullRequestId,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("expectedHeadOid") String expectedHeadOid
) {
}
