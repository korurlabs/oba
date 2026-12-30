package com.korur.oba.apps.skills.lesson.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;
import com.korur.oba.apps.skills.session.constant.SessionConstant;

/**
 * A lesson added from a checkout. The organization and the author come from the machine token. The
 * optional source, url and excerpt name the event that led to the lesson, for its reviewer; the url is
 * checked by {@link com.korur.oba.apps.skills.lesson.validator.LessonValidator#ensureEvidenceUrlAllowed}.
 */
@Schema(description = "A lesson a machine records")
public record LessonDeliveryRequest(
        @Schema(description = "The checkout's git remote, in any form git accepts; Skills normalises it",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "git@github.com:korurlabs/village.git")
        @NotBlank(message = LessonConstant.REMOTE_URL_REQUIRED_MESSAGE)
        @Size(max = LessonConstant.REMOTE_URL_MAX_LENGTH, message = LessonConstant.REMOTE_URL_SIZE_MESSAGE)
        String remoteUrl,

        @Schema(description = "The rule as a sentence, 1 to 300 characters", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Run the migration before the entity change")
        @NotBlank(message = LessonConstant.TITLE_REQUIRED_MESSAGE)
        @Size(min = LessonConstant.TITLE_MIN_LENGTH, max = LessonConstant.TITLE_MAX_LENGTH,
                message = LessonConstant.TITLE_SIZE_MESSAGE)
        @Pattern(regexp = LessonConstant.VISIBLE_TEXT_PATTERN, message = LessonConstant.TITLE_CHARACTERS_MESSAGE)
        String title,

        @Schema(description = "What went wrong, why, and the correct approach, as markdown, 1 to 4000 characters",
                requiredMode = Schema.RequiredMode.REQUIRED,
                example = "The context failed schema validation because the entity landed first.")
        @NotBlank(message = LessonConstant.BODY_REQUIRED_MESSAGE)
        @Size(min = LessonConstant.BODY_MIN_LENGTH, max = LessonConstant.BODY_MAX_LENGTH,
                message = LessonConstant.BODY_SIZE_MESSAGE)
        @Pattern(regexp = LessonConstant.VISIBLE_TEXT_PATTERN, message = LessonConstant.BODY_CHARACTERS_MESSAGE)
        String body,

        @Schema(description = "True applies the lesson to the whole organization; false to the checkout's repository",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
        boolean repoWide,

        @Schema(description = "The Claude Code session that records the lesson; Skills need not know it yet", nullable = true,
                example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        @Pattern(regexp = SessionConstant.SESSION_ID_PATTERN, message = LessonConstant.CLAUDE_SESSION_ID_INVALID_MESSAGE)
        String claudeSessionId,

        @Schema(description = "Where the event that led to the lesson happened; with url and excerpt, or none of them",
                nullable = true, example = "PR_REVIEW")
        LessonEvidenceSource source,

        @Schema(description = "https link to that event on github.com or on a ticket host of the organization, at most "
                + "500 characters; with source and excerpt, or none of them", nullable = true,
                example = "https://github.com/korurlabs/oba/pull/42#discussion_r1")
        String url,

        @Schema(description = "Plain text quoted from that event, 1 to 2000 characters; with source and url, or none of "
                + "them. Shown to reviewers, never to sessions", nullable = true,
                example = "Run the migration before you change the entity.")
        @Size(min = LessonConstant.EXCERPT_MIN_LENGTH, max = LessonConstant.EXCERPT_MAX_LENGTH,
                message = LessonConstant.EXCERPT_SIZE_MESSAGE)
        @Pattern(regexp = LessonConstant.VISIBLE_TEXT_PATTERN, message = LessonConstant.EXCERPT_CHARACTERS_MESSAGE)
        String excerpt
) {

    /**
     * Evidence is one record, so a part of it alone would show a reviewer a link without its context or
     * a quote without its link.
     */
    @Schema(hidden = true)
    @AssertTrue(message = LessonConstant.EVIDENCE_INCOMPLETE_MESSAGE)
    public boolean isEvidenceCompleteOrAbsent() {
        boolean none = source == null && url == null && excerpt == null;
        boolean complete = source != null && url != null && !url.isBlank() && excerpt != null && !excerpt.isBlank();
        return none || complete;
    }

    /**
     * Whether the lesson comes with the event that led to it.
     *
     * @return true when source, url and excerpt are all given
     */
    public boolean hasEvidence() {
        return source != null;
    }
}
