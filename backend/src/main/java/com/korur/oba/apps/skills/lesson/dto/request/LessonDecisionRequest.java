package com.korur.oba.apps.skills.lesson.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.enums.LessonDecision;

/**
 * A reviewer's decision on a lesson. Which decision applies depends on the lesson's status, which
 * {@link com.korur.oba.apps.skills.lesson.validator.LessonValidator} checks.
 */
@Schema(description = "A reviewer's decision on a lesson")
public record LessonDecisionRequest(
        @Schema(description = "APPROVE a PROPOSED or APPROVED lesson, REJECT a PROPOSED one, RETIRE an APPROVED one",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "APPROVE")
        @NotNull(message = LessonConstant.DECISION_REQUIRED_MESSAGE)
        LessonDecision decision,

        @Schema(description = "Why, 1 to 500 characters; required to reject or retire, optional to approve", nullable = true,
                example = "The rule already lives in the contributing guide")
        @Size(min = LessonConstant.REASON_MIN_LENGTH, max = LessonConstant.REASON_MAX_LENGTH,
                message = LessonConstant.REASON_SIZE_MESSAGE)
        String reason
) {

    /**
     * A rejection or retirement stays readable to the author and to later reviewers only with its reason.
     */
    @Schema(hidden = true)
    @AssertTrue(message = LessonConstant.REASON_REQUIRED_MESSAGE)
    public boolean isReasonGivenWhereRequired() {
        return decision == null || decision == LessonDecision.APPROVE || (reason != null && !reason.isBlank());
    }
}
