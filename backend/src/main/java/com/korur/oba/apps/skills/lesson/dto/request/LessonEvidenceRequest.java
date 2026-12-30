package com.korur.oba.apps.skills.lesson.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;
import com.korur.oba.apps.skills.session.constant.SessionConstant;

/**
 * A later event an approved lesson would have prevented, sent from a checkout. The url is checked by
 * {@link com.korur.oba.apps.skills.lesson.validator.LessonValidator#ensureEvidenceUrlAllowed}, so every
 * refused link answers the same code.
 */
@Schema(description = "A recurrence of an approved lesson")
public record LessonEvidenceRequest(
        @Schema(description = "Where the event happened", requiredMode = Schema.RequiredMode.REQUIRED, example = "PR_REVIEW")
        @NotNull(message = LessonConstant.SOURCE_REQUIRED_MESSAGE)
        LessonEvidenceSource source,

        @Schema(description = "https link to the event on github.com or on a ticket host of the organization, at most 500 "
                + "characters", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "https://github.com/korurlabs/oba/pull/42#discussion_r1")
        @NotBlank(message = LessonConstant.URL_REQUIRED_MESSAGE)
        String url,

        @Schema(description = "Plain text quoted from the event, 1 to 2000 characters; shown to reviewers, never to sessions",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Run the migration before you change the entity.")
        @NotBlank(message = LessonConstant.EXCERPT_REQUIRED_MESSAGE)
        @Size(min = LessonConstant.EXCERPT_MIN_LENGTH, max = LessonConstant.EXCERPT_MAX_LENGTH,
                message = LessonConstant.EXCERPT_SIZE_MESSAGE)
        @Pattern(regexp = LessonConstant.VISIBLE_TEXT_PATTERN, message = LessonConstant.EXCERPT_CHARACTERS_MESSAGE)
        String excerpt,

        @Schema(description = "The Claude Code session that met the event; Skills need not know it yet", nullable = true,
                example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        @Pattern(regexp = SessionConstant.SESSION_ID_PATTERN, message = LessonConstant.CLAUDE_SESSION_ID_INVALID_MESSAGE)
        String claudeSessionId
) {
}
