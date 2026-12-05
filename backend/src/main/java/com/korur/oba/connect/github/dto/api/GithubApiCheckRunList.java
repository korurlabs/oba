package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One page of GET /repos/{owner}/{repo}/commits/{ref}/check-runs.
 *
 * @param totalCount the number of check runs that match, over all pages
 * @param checkRuns  the check runs of this page
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiCheckRunList(
        @JsonProperty("total_count") int totalCount,
        @JsonProperty("check_runs") List<GithubApiCheckRun> checkRuns
) {
}
