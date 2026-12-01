package com.korur.oba.apps.kaya.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;

/**
 * One counting comment of a review send, named by its kind and its GitHub ID as the ticket's runs in Kaya list
 * it: each kind is a GitHub list with IDs of its own, so the ID alone does not name the comment.
 */
@Schema(description = "Agent review send comment request")
public record AgentReviewSendCommentRequest(

        @Schema(description = "GitHub list the comment comes from, as the ticket's runs in Kaya list it",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "REVIEW_COMMENT")
        @NotNull(message = "A comment kind is required")
        AgentReviewCommentKind kind,

        @Schema(description = "GitHub's ID of the comment within the list of its kind, as the ticket's runs in "
                + "Kaya list it",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "1873625419")
        @NotNull(message = "A comment id is required")
        Long id
) {
}
