package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The body {@link com.korur.oba.connect.github.client.GithubReviewerClient} sends to POST /graphql to turn
 * auto-merge on or off for a pull request: the enablePullRequestAutoMerge or disablePullRequestAutoMerge mutation
 * and its variables (https://docs.github.com/en/graphql/reference/pulls). The values travel as GraphQL variables,
 * never inside the query text, so no value can change the mutation.
 *
 * Like every record in this package, it carries the GithubApi prefix because it mirrors GitHub's own JSON, with
 * GitHub's field names, and it never leaves the connector.
 *
 * @param query     the mutation that turns auto-merge on or off, a constant of
 *                  {@link com.korur.oba.connect.github.constant.GithubConstant}
 * @param variables the pull request the mutation names, and the expected head when it turns auto-merge on
 */
public record GithubApiAutoMergeRequest(
        @JsonProperty("query") String query,
        @JsonProperty("variables") GithubApiAutoMergeVariables variables
) {
}
