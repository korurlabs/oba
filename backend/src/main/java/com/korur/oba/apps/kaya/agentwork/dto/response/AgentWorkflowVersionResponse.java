package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Response DTO for one published version of a loop workflow: which version it is, the SHA-256 a run's brief
 * names beside it, where it came from and who published it. The text itself is served only in a run's brief.
 */
@Schema(description = "Agent workflow version")
public record AgentWorkflowVersionResponse(

        @Schema(description = "Version id", example = "5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d")
        UUID id,

        @Schema(description = "Workflow name", example = "agent-run-build")
        String name,

        @Schema(description = "Version number within the workflow, starting at 1", example = "3")
        int versionNumber,

        @Schema(description = "SHA-256 of the workflow text as 64 lower-case hexadecimal characters",
                example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String sha256,

        @Schema(description = "Full SHA of the source commit the text was published from",
                example = "0123456789abcdef0123456789abcdef01234567")
        String sourceCommit,

        @Schema(description = "Whether runs are served this version", example = "true")
        boolean active,

        @Schema(description = "When the version was published", example = "2026-11-30T09:15:00Z")
        Instant publishedAt,

        @Schema(description = "User id of the publisher", example = "9a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9")
        UUID publishedById,

        @Schema(description = "First name of the publisher", nullable = true, example = "Ada")
        String publishedByFirstName,

        @Schema(description = "Last name of the publisher", nullable = true, example = "Lovelace")
        String publishedByLastName
) {
}
