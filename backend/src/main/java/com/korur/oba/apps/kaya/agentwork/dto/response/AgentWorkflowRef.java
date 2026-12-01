package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * The loop workflow a run follows, as a required pack of the organization delivers it in an approved
 * version: the run never reads a workflow from its checkout.
 */
@Schema(description = "Loop workflow served to a run")
public record AgentWorkflowRef(
        @Schema(description = "Name of the workflow", example = "agent-run-plan")
        String name,
        @Schema(description = "Number of the pack version that delivers the workflow", example = "3")
        Integer versionNumber,
        @Schema(description = "Text of the workflow", example = "# Plan run\n1. Read the ticket.")
        String content,
        @Schema(description = "SHA-256 of the text, 64 lower-case hexadecimal characters",
                example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String sha256
) {
}
