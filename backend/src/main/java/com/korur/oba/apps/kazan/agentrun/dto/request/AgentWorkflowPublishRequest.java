package com.korur.oba.apps.kazan.agentrun.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;

/**
 * Request payload used to publish a new version of a loop workflow. The version number, the SHA-256 of the
 * content, the publisher and the time are set by the server, never taken from the client.
 */
@Schema(description = "Agent workflow publish request")
public record AgentWorkflowPublishRequest(

        // Name of the workflow; the new version becomes its active one.
        @Schema(description = "Workflow name: agent-run-plan, agent-run-build or agent-run-fix",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "agent-run-build")
        @NotBlank(message = "Workflow name is required")
        @Pattern(regexp = AgentWorkflowConstant.WORKFLOW_NAME_REGEX,
                message = "Workflow name must be agent-run-plan, agent-run-build or agent-run-fix")
        String name,

        // Text a run's brief serves for this workflow.
        @Schema(description = "Workflow text, 1 to 100,000 characters", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "# Build run\n\n1. Rebase on the newest default branch.")
        @NotBlank(message = "Workflow content is required")
        @Size(max = AgentWorkflowConstant.MAX_CONTENT_LENGTH,
                message = "Workflow content must be at most 100,000 characters")
        String content,

        // Commit of the source repository the text was taken from.
        @Schema(description = "Full SHA of the source commit the text was published from",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0123456789abcdef0123456789abcdef01234567")
        @NotBlank(message = "Source commit is required")
        @Pattern(regexp = AgentWorkflowConstant.SOURCE_COMMIT_REGEX,
                message = "Source commit must be 40 lower-case hexadecimal characters")
        String sourceCommit
) {
}
