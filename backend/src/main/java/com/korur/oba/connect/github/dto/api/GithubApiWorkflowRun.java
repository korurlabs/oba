package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal

/**
 * A GitHub Actions workflow run, as GET /repos/{owner}/{repo}/actions/runs and the
 * workflow_run webhook event carry it.
 *
 * @param id             the run id
 * @param name           the workflow name
 * @param path           the workflow file, for example ".github/workflows/ci.yml"
 * @param event          the event that started the run, for example "pull_request"
 * @param status         for example "queued", "in_progress" or "completed"
 * @param conclusion     for example "success", "failure" or "skipped"; null until the run completes
 * @param headSha        the commit the run ran on
 * @param headBranch     the branch the run ran on
 * @param headRepository the repository that holds that branch: this repository, or a fork for a
 *                       fork's pull request; null when GitHub leaves it out
 * @param runAttempt     the attempt, from 1
 * @param pullRequests   the pull requests the run belongs to
 * @param htmlUrl        the run on github.com
 * @param createdAt      when it was created
 * @param updatedAt      when it last changed
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiWorkflowRun(
        @JsonProperty("id") long id,
        @JsonProperty("name") String name,
        @JsonProperty("path") String path,
        @JsonProperty("event") String event,
        @JsonProperty("status") String status,
        @JsonProperty("conclusion") String conclusion,
        @JsonProperty("head_sha") String headSha,
        @JsonProperty("head_branch") String headBranch,
        @JsonProperty("head_repository") GithubApiRepository headRepository,
        @JsonProperty("run_attempt") int runAttempt,
        @JsonProperty("pull_requests") List<GithubApiWorkflowRunPullRequest> pullRequests,
        @JsonProperty("html_url") String htmlUrl,
        @JsonProperty("created_at") Instant createdAt,
        @JsonProperty("updated_at") Instant updatedAt
) {
}
