package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewAutoMerge;

/**
 * The review GitHub stored for the reviewer agent, as {@link com.korur.oba.connect.github.dto.GithubReviewPayload}
 * reports it, and what became of GitHub's auto-merge, see {@link AgentReviewAutoMerge}.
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
        @Schema(description = "What became of GitHub's auto-merge; the review is posted in every case. ENABLED: turned "
                + "on for the approved head. NOT_REQUESTED: not asked for; on an agent's pull request that is not "
                + "cleared or got a request for changes, GitHub also showed the setting as off or accepted turning it "
                + "off, but a pull request already in the merge queue stays there. FAILED: not turned on, the head "
                + "could not be judged, an older auto-merge was not confirmed off before the approval, a request for "
                + "changes or a run crossed the approval or could not be ruled out, or, after a request for changes, "
                + "its record or the turn-off of an older auto-merge failed; the pull request may still merge or "
                + "already be queued, so a person checks it",
                example = "ENABLED", requiredMode = Schema.RequiredMode.REQUIRED)
        AgentReviewAutoMerge autoMerge
) {
}
