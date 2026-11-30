package com.korur.oba.apps.kazan.agentrun.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * One failed CI job of the pull request's head, with the end of its log, served to a CI fix run.
 */
@Schema(description = "Failed CI job served to a CI fix run")
public record AgentCiFailureRef(
        @Schema(description = "Name of the workflow", example = "backend-ci")
        String workflowName,
        @Schema(description = "Name of the failed job", example = "verify")
        String jobName,
        @Schema(description = "Link to the job on GitHub",
                example = "https://github.com/korurlabs/sandbox/actions/runs/123/job/456")
        String url,
        @Schema(description = "The last lines of the job's log", example = "[ERROR] Tests run: 12, Failures: 1")
        String logTail
) {
}
