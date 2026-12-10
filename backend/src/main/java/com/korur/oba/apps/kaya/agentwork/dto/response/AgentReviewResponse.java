package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * The review GitHub stored for the reviewer agent, as {@link com.korur.oba.connect.github.dto.GithubReviewPayload}
 * reports it.
 */
@Schema(description = "A pull request review posted for the reviewer agent")
public record AgentReviewResponse(
        @Schema(description = "GitHub's ID of the review", example = "80")
        long reviewId,
        @Schema(description = "The review's state on GitHub", example = "APPROVED")
        String state,
        @Schema(description = "The review on GitHub", example = "https://github.com/korurlabs/oba/pull/42#pullrequestreview-80")
        String url
) {
}
