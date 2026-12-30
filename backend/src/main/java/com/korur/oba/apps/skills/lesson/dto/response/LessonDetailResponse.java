package com.korur.oba.apps.skills.lesson.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonEvidenceResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonReferenceResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonSessionResponse;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;

@Builder
@Schema(description = "A lesson with the session that recorded it")
public record LessonDetailResponse(
        @Schema(description = "Lesson id", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID id,

        @Schema(description = "The rule as a sentence", example = "Run the migration before the entity change")
        String title,

        @Schema(description = "What went wrong, why, and the correct approach, as markdown",
                example = "The context failed schema validation because the entity landed first.")
        String body,

        @Schema(description = "The repository; null for a lesson of the whole organization", nullable = true)
        LessonReferenceResponse repository,

        @Schema(description = "The author")
        LessonReferenceResponse user,

        @Schema(description = "The Claude Code session that recorded the lesson; Skills may not know the session. "
                + "Null when the session is not yours to read", nullable = true, example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        String claudeSessionId,

        @Schema(description = "When the lesson was created", example = "2026-10-25T09:00:00Z")
        Instant createdAt,

        @Schema(description = "When the lesson was last changed", example = "2026-10-25T09:00:00Z")
        Instant updatedAt,

        @Schema(description = "Whether the signed-in user may edit and delete: the author, an ADMIN or an OWNER", example = "true")
        boolean canEdit,

        @Schema(description = "The session that recorded the lesson; null when none did, Skills does not know it, "
                + "or the session is not yours to read", nullable = true)
        LessonSessionResponse session,

        @Schema(description = "Where the review stands; only APPROVED lessons reach sessions", example = "PROPOSED")
        LessonStatus status,

        @Schema(description = "Who made the decision that set the status; null while nobody decided", nullable = true)
        LessonReferenceResponse decidedBy,

        @Schema(description = "When that decision was made", nullable = true, example = "2026-10-25T09:00:00Z")
        Instant decidedAt,

        @Schema(description = "Why, as the reviewer wrote it", nullable = true, example = "The rule already lives in the contributing guide")
        String decisionReason,

        @Schema(description = "How often the lesson was needed again since the last decision, or since its creation while nobody decided",
                example = "3")
        long recurrences,

        @Schema(description = "Whether the signed-in user may make a decision on the lesson now: an ADMIN or OWNER who "
                + "neither wrote it nor owns the agent that did, while it is PROPOSED or APPROVED", example = "false")
        boolean canDecide,

        @Schema(description = "The newest 50 events behind the lesson, newest first; recurrences is counted over every "
                + "event, not only these. A HUMAN_CORRECTION event quotes a session, so it is left out when that "
                + "user's sessions are not yours to read")
        List<LessonEvidenceResponse> evidence
) {
}
