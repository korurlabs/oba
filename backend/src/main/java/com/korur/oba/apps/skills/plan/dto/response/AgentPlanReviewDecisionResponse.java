package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.enums.AgentPlanReviewDecision;

/**
 * The reviewer agent's verdict as Skills stored it: the feedback row on the version, which the plan page shows like an
 * admin's decision.
 */
@Builder
@Schema(description = "The reviewer agent's verdict on an agent plan, as stored")
public record AgentPlanReviewDecisionResponse(
        @Schema(description = "The plan", example = "2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID planId,

        @Schema(description = "The version the verdict was given on", example = "7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        UUID versionId,

        @Schema(description = "APPROVE or REQUEST_CHANGES", example = "APPROVE")
        AgentPlanReviewDecision decision,

        @Schema(description = "The stored feedback", example = "0b8e5f4a-6c2d-4b9e-8a1f-7d3c2b1a0e9f")
        UUID feedbackId
) {
}
