package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * A job of a workflow run, as GET /repos/{owner}/{repo}/actions/runs/{run_id}/jobs returns it.
 *
 * @param id          the job id, which names its log
 * @param runId       the run the job belongs to
 * @param name        the job name
 * @param status      for example "queued", "in_progress" or "completed"
 * @param conclusion  for example "success" or "failure"; null until the job completes
 * @param startedAt   when it started
 * @param completedAt when it completed, null before
 * @param htmlUrl     the job on github.com
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiWorkflowJob(
        @JsonProperty("id") long id,
        @JsonProperty("run_id") long runId,
        @JsonProperty("name") String name,
        @JsonProperty("status") String status,
        @JsonProperty("conclusion") String conclusion,
        @JsonProperty("started_at") Instant startedAt,
        @JsonProperty("completed_at") Instant completedAt,
        @JsonProperty("html_url") String htmlUrl
) {
}
