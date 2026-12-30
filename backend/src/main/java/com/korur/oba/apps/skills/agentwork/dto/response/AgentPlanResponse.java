package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

/**
 * One plan version as the ticket's runs in Skills show it: the text an approver reads, its decision, and whether the
 * ticket changed after the plan run read it, with the title and description that run read.
 */
@Builder
@Schema(description = "Agent plan version among the ticket's runs in Skills")
public record AgentPlanResponse(
        @Schema(description = "ID of the plan version, which the ticket's runs name",
                example = "7c6d5e4f-3a2b-4c1d-9e8f-7a6b5c4d3e2f")
        UUID id,
        @Schema(description = "ID of the ticket's AGENT plan in Skills, where a person approves the version or "
                + "requests changes", example = "3e2d1c0b-9a8f-4e7d-8c6b-5a4f3e2d1c0b")
        UUID planId,
        @Schema(description = "Version number within the ticket, from 1", example = "2")
        int versionNumber,
        @Schema(description = "Repository as owner/name", example = "korurlabs/sandbox")
        String repositoryFullName,
        @Schema(description = "Plan text as the agent wrote it; a client shows it as plain text",
                example = "1. Add the lookup that ignores case.")
        String content,
        @Schema(description = "SHA-256 of the plan text, 64 lower-case hexadecimal characters",
                example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String sha256,
        @Schema(description = "Paths or directory prefixes the build will touch",
                example = "[\"backend/src/main/java/com/example/\"]")
        List<String> fileScope,
        @Schema(description = "Review state of the plan when this is its newest version; null for an older "
                + "version", nullable = true, example = "OPEN")
        PlanReviewState reviewState,
        @Schema(description = "First name of the person who decided; null while undecided or without a name",
                nullable = true, example = "Ada")
        String decidedByFirstName,
        @Schema(description = "Last name of the person who decided; null while undecided or without a name",
                nullable = true, example = "Lovelace")
        String decidedByLastName,
        @Schema(description = "When the version was decided; null while undecided", nullable = true,
                example = "2026-11-30T10:00:00Z")
        Instant decidedAt,
        @Schema(description = "The decider's comment; null when none was given", nullable = true,
                example = "Keep the old lookup for the API clients.")
        String decisionComment,
        @Schema(description = "When the plan run stored the version", example = "2026-11-30T09:30:00Z")
        Instant createdAt,
        @Schema(description = "True when the ticket's title or description changed after the plan run read them",
                example = "false")
        boolean ticketChanged,
        @Schema(description = "Title the plan run read; null when that run is gone", nullable = true,
                example = "Add export")
        String servedTitle,
        @Schema(description = "Description the plan run read; null when it had none", nullable = true,
                example = "Export the board as CSV.")
        String servedDescription
) {
}
