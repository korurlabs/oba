package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * One CI workflow run that failed on the pull request's head when its verdict turned RED, served to a CI
 * fix run. Kazan names the workflow and links its run; the session reads the failed jobs and their logs on
 * GitHub, so the job and the log tail are empty.
 */
@Schema(description = "Failed CI workflow run served to a CI fix run")
public record AgentCiFailureRef(
        @Schema(description = "Name of the workflow", example = "backend-ci")
        String workflowName,
        @Schema(description = "Name of the failed job; null, the workflow run is named instead", nullable = true,
                example = "verify")
        String jobName,
        @Schema(description = "Link to the failed workflow run on GitHub",
                example = "https://github.com/korurlabs/sandbox/actions/runs/123")
        String url,
        @Schema(description = "The last lines of the job's log; null, the session reads the log on GitHub",
                nullable = true, example = "[ERROR] Tests run: 12, Failures: 1")
        String logTail
) {
}
