package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

/**
 * One version of an AGENT plan as the reviewer agent reads it before its verdict: the plan text, the ticket it was
 * written for and the repository it changes. latest and reviewState tell the reviewer whether a verdict is still
 * possible, because only the latest version of a plan that is still OPEN takes one.
 */
@Builder
@Schema(description = "One version of an agent plan, as the reviewer agent reads it")
public record AgentPlanReviewResponse(
        @Schema(description = "The plan", example = "2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID planId,

        @Schema(description = "The version", example = "7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        UUID versionId,

        @Schema(description = "Whether the version is the plan's latest, the only one that takes a verdict",
                example = "true")
        boolean latest,

        @Schema(description = "The plan's review state; OPEN while it waits for a verdict", example = "OPEN")
        PlanReviewState reviewState,

        @Schema(description = "The ticket the plan was written for; null when the ticket was removed", nullable = true)
        AgentPlanReviewTicketResponse ticket,

        @Schema(description = "The repository the plan changes, as owner/name; null when it is not known",
                nullable = true, example = "korurlabs/oba")
        String repository,

        @Schema(description = "The version's full plan text, Markdown", example = "# Plan\n\n1. Add the endpoint")
        String content
) {
}
