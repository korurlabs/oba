package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One page of GET /repos/{owner}/{repo}/actions/runs.
 *
 * @param totalCount   the number of runs that match, over all pages
 * @param workflowRuns the runs of this page
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiWorkflowRunList(
        @JsonProperty("total_count") int totalCount,
        @JsonProperty("workflow_runs") List<GithubApiWorkflowRun> workflowRuns
) {
}
