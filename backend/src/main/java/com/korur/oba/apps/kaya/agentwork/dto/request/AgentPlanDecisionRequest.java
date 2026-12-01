package com.korur.oba.apps.kaya.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanDecision;

/**
 * Request payload of a person's decision on a plan version.
 */
@Schema(description = "Agent plan decision request")
public record AgentPlanDecisionRequest(

        // The version the person read; a newer version answers 409 instead of being decided unread.
        @Schema(description = "Version number the decision is for", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2")
        @NotNull(message = "Version number is required")
        @Positive(message = "Version number must be positive")
        Integer versionNumber,

        @Schema(description = "APPROVE or REJECT", requiredMode = Schema.RequiredMode.REQUIRED, example = "REJECT")
        @NotNull(message = "Decision is required")
        AgentPlanDecision decision,

        @Schema(description = "What the agent should change, 1 to 10,000 characters; required to reject, "
                + "optional to approve", example = "Keep the public method signature; add the test first.")
        @Size(max = AgentRunConstant.MAX_DECISION_COMMENT_LENGTH,
                message = "Comment must be at most 10000 characters")
        String comment
) {
}
