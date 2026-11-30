package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The body of POST /repos/{owner}/{repo}/check-runs for a check that is finished when it is
 * posted (https://docs.github.com/en/rest/checks/runs#create-a-check-run).
 *
 * @param name       the check's name, which a ruleset may require
 * @param headSha    the commit the check is for
 * @param status     "completed"
 * @param conclusion the check's result
 * @param externalId the caller's own reference for the check
 * @param output     the title and summary shown on the check's page
 */
public record GithubApiCheckRunRequest(
        @JsonProperty("name") String name,
        @JsonProperty("head_sha") String headSha,
        @JsonProperty("status") String status,
        @JsonProperty("conclusion") String conclusion,
        @JsonProperty("external_id") String externalId,
        @JsonProperty("output") Output output
) {

    /**
     * The check's page text; GitHub requires both when output is given.
     *
     * @param title   the title
     * @param summary the summary, Markdown
     */
    public record Output(
            @JsonProperty("title") String title,
            @JsonProperty("summary") String summary
    ) {
    }
}
