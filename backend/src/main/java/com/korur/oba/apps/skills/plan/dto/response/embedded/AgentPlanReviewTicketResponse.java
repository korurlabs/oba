package com.korur.oba.apps.skills.plan.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal

/**
 * The ticket an AGENT plan was written for, as the reviewer agent reads it: the plan is judged against what the
 * ticket asks, so the review shows the ticket's own words next to the plan.
 */
@Builder
@Schema(description = "The ticket an agent plan was written for")
public record AgentPlanReviewTicketResponse(
        @Schema(description = "The ticket's key", example = "KZN-311")
        String key,

        @Schema(description = "The ticket's title", example = "Add the plan review endpoints")
        String title,

        @Schema(description = "The ticket's description; null when it has none", nullable = true,
                example = "The reviewer agent reads and decides agent plans")
        String description
) {
}
