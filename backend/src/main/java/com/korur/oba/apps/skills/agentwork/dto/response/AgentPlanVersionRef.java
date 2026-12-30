package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

/**
 * One plan version as a brief serves it: the approved plan of a build or fix run, or each earlier
 * version for a plan run that plans again, with all feedback people gave on it.
 */
@Builder
@Schema(description = "Plan version served to a run")
public record AgentPlanVersionRef(
        @Schema(description = "Version number within the ticket, from 1", example = "2")
        int versionNumber,
        @Schema(description = "Repository as owner/name", example = "korurlabs/sandbox")
        String repository,
        @Schema(description = "Plan text", example = "1. Add the lookup that ignores case.")
        String content,
        @Schema(description = "SHA-256 of the plan text",
                example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String sha256,
        @Schema(description = "Paths or directory prefixes the build will touch",
                example = "[\"backend/src/main/java/com/example/\"]")
        List<String> fileScope,
        @Schema(description = "Review state of the plan when this is its newest version; null for an older "
                + "version", nullable = true, example = "CHANGES_REQUESTED")
        PlanReviewState reviewState,
        @Schema(description = "Every APPROVE, REQUEST_CHANGES and COMMENT given on the version, oldest first, "
                + "with its line anchors and the reviewer's display name")
        List<PlanFeedbackResponse> feedback
) {
}
