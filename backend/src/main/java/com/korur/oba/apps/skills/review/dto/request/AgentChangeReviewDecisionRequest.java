package com.korur.oba.apps.skills.review.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.review.constant.ReviewConstant;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;

/**
 * The reviewer agent's decision on a config change in review. The version is named by its id, the id the review fire
 * carried, and by the time it was submitted, as the agent's read of the change returned it. A rejection sends a version
 * back to its proposer as a draft under the same id, and a later submit puts it back in review with new content, so the
 * id alone does not say which content the agent read; the submit time does, and a decision on an older submit is
 * refused. The comment has the length limit of a person's review. Only {@link ReviewDecision#APPROVE} and
 * {@link ReviewDecision#REJECT} are taken, since the agent decides and does not discuss; that a REJECT has a comment
 * that is not blank is checked by the service, and a blank comment on an APPROVE is stored as none.
 */
@Schema(description = "The reviewer agent's decision on a config change in review")
public record AgentChangeReviewDecisionRequest(
        @Schema(description = "The version the agent read; it must be in review", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        @NotNull(message = ReviewConstant.VERSION_ID_REQUIRED_MESSAGE)
        UUID versionId,

        @Schema(description = "When the version was submitted, as the agent's read of the change returned it; a "
                + "decision on an older submit of the same version is refused", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-21T09:15:00.123456Z")
        @NotNull(message = ReviewConstant.SUBMITTED_AT_REQUIRED_MESSAGE)
        Instant submittedAt,

        @Schema(description = "APPROVE releases the version, REJECT sends it back to its proposer as a draft; COMMENT is "
                + "refused", requiredMode = Schema.RequiredMode.REQUIRED, example = "APPROVE")
        @NotNull(message = ReviewConstant.DECISION_REQUIRED_MESSAGE)
        ReviewDecision decision,

        @Schema(description = "The agent's words; required and not blank for REJECT, optional for APPROVE, where a blank "
                + "comment is stored as none", nullable = true,
                example = "The new rule contradicts the logging convention; keep LoggingService")
        @Size(max = ReviewConstant.COMMENT_MAX_LENGTH, message = ReviewConstant.COMMENT_SIZE_MESSAGE)
        String comment
) {
}
