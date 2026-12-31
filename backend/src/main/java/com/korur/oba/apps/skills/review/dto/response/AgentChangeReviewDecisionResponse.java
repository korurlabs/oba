package com.korur.oba.apps.skills.review.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The reviewer agent's decision on a config change, as stored, with the status the decision left the version in.
 */
@Builder
@Schema(description = "The reviewer agent's decision on a config change, as stored")
public record AgentChangeReviewDecisionResponse(
        @Schema(description = "The version the decision was given on", example = "7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        UUID versionId,

        @Schema(description = "APPROVE or REJECT", example = "APPROVE")
        String decision,

        @Schema(description = "The version's status after the decision: APPROVED after an approval, DRAFT after a "
                + "rejection", example = "APPROVED")
        String status,

        @Schema(description = "The stored review", example = "0b8e5f4a-6c2d-4b9e-8a1f-7d3c2b1a0e9f")
        UUID reviewId
) {
}
