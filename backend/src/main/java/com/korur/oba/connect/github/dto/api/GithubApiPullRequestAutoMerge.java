package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Whether auto-merge is on for a pull request, as GitHub answers GET /repos/{owner}/{repo}/pulls/{number}
 * (https://docs.github.com/en/rest/pulls/pulls#get-a-pull-request).
 *
 * Bigger picture:
 * The number and the state are read with it, to tell the open pull request that was asked for from any other
 * answer: without them, an empty answer or a merged pull request would look the same as auto-merge being off.
 *
 * Like every record in this package, it carries the GithubApi prefix because it mirrors GitHub's own JSON, with
 * GitHub's field names, and it never leaves the connector.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-23
 * @updated 2026-12-23
 * @param number    the pull request's number; null when the answer is not a pull request
 * @param state     "open" or "closed"; a merged pull request is closed
 * @param autoMerge the auto-merge that is on; null when auto-merge is off
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiPullRequestAutoMerge(
        @JsonProperty("number") Integer number,
        @JsonProperty("state") String state,
        @JsonProperty("auto_merge") AutoMerge autoMerge
) {

    /**
     * Purpose:
     * The auto-merge that is on for a pull request.
     *
     * Bigger picture:
     * That it is there is what says auto-merge is on.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-23
     * @param mergeMethod how GitHub will merge the pull request: "merge", "squash" or "rebase"
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AutoMerge(
            @JsonProperty("merge_method") String mergeMethod
    ) {
    }
}
