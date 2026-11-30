package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One check run as GitHub answers POST /repos/{owner}/{repo}/check-runs or lists it under
 * GET /repos/{owner}/{repo}/commits/{ref}/check-runs: its ID, what tells the approvals App's own
 * human approval check apart from any other, and whether it passed.
 *
 * @param id         GitHub's ID of the check run
 * @param name       the check's name
 * @param externalId the reference the poster gave it; null when it gave none
 * @param conclusion the outcome, such as "success" or "failure"; null while the run is not completed
 * @param app        the GitHub App that posted it; null when no App did
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiCheckRun(
        @JsonProperty("id") Long id,
        @JsonProperty("name") String name,
        @JsonProperty("external_id") String externalId,
        @JsonProperty("conclusion") String conclusion,
        @JsonProperty("app") App app
) {

    /**
     * The GitHub App that posted a check run, read only for its ID.
     *
     * @param id the App's ID
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record App(
            @JsonProperty("id") Long id
    ) {
    }
}
