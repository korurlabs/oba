package com.korur.oba.apps.skills.plan.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.plan.enums.AgentPlanReviewDecision;

/**
 * The reviewer agent's verdict on one version of an AGENT plan. The version is named by its id, the id the review
 * fire carried, so the verdict lands on the content the reviewer read. The comment has the length limit of a
 * person's plan feedback. An {@link AgentPlanReviewDecision#APPROVE} may come with an empty comment, which the
 * reviewer's command line sends when it has nothing to add, so a blank comment is stored as none. That a
 * {@link AgentPlanReviewDecision#REQUEST_CHANGES} has a comment that is not blank is checked by the service, which
 * answers SKL_PLN_002 like a person's feedback without one.
 */
@Schema(description = "The reviewer agent's verdict on one version of an agent plan")
public record AgentPlanReviewDecisionRequest(
        @Schema(description = "The plan", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        @NotNull(message = PlanConstant.PLAN_ID_REQUIRED_MESSAGE)
        UUID planId,

        @Schema(description = "The version the reviewer read; it must be the plan's latest",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        @NotNull(message = PlanConstant.VERSION_ID_REQUIRED_MESSAGE)
        UUID versionId,

        @Schema(description = "APPROVE or REQUEST_CHANGES", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "REQUEST_CHANGES")
        @NotNull(message = PlanConstant.DECISION_REQUIRED_MESSAGE)
        AgentPlanReviewDecision decision,

        @Schema(description = "The reviewer's words; required and not blank for REQUEST_CHANGES, optional for "
                + "APPROVE, where a blank comment is stored as none", nullable = true,
                example = "Step 3 changes the entity without a migration; add the migration first")
        @Size(max = PlanConstant.COMMENT_MAX_LENGTH, message = PlanConstant.REVIEWER_COMMENT_SIZE_MESSAGE)
        String comment
) {
}
