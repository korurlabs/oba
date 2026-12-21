package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;

/**
 * The review GitHub stored for the reviewer agent, as {@link com.korur.oba.connect.github.dto.GithubReviewPayload}
 * reports it, and whether GitHub's auto-merge was turned on after it.
 */
@Builder
@Schema(description = "A pull request review posted for the reviewer agent")
public record AgentReviewResponse(
        @Schema(description = "GitHub's ID of the review", example = "80")
        long reviewId,
        @Schema(description = "The review's state on GitHub", example = "APPROVED")
        String state,
        @Schema(description = "The review on GitHub", example = "https://github.com/korurlabs/oba/pull/42#pullrequestreview-80")
        String url,
        @Schema(description = "Whether GitHub's auto-merge was turned on: only after an approval of a pull request "
                + "an agent run opened; FAILED leaves the review posted for a person to merge",
                example = "ENABLED", requiredMode = Schema.RequiredMode.REQUIRED)
        AgentReviewAutoMerge autoMerge
) {
}
