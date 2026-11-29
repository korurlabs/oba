package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One page of GET /repos/{owner}/{repo}/actions/runs/{run_id}/jobs.
 *
 * @param totalCount the number of jobs of the run, over all pages
 * @param jobs       the jobs of this page
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiWorkflowJobList(
        @JsonProperty("total_count") int totalCount,
        @JsonProperty("jobs") List<GithubApiWorkflowJob> jobs
) {
}
