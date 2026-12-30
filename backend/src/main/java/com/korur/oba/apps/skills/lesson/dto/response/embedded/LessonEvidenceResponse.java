package com.korur.oba.apps.skills.lesson.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;

/**
 * One event behind a lesson, as its reviewer reads it in
 * {@link com.korur.oba.apps.skills.lesson.dto.response.LessonDetailResponse#evidence()}. It tells the
 * reviewer why the lesson exists and how often its mistake happened again since the last decision. The
 * excerpt is the sender's own plain text, so the web app shows it as text; the machine show leaves the
 * evidence out, because sessions never read it.
 */
@Builder
@Schema(description = "An event behind a lesson: the one that led to it, or a later one it would have prevented")
public record LessonEvidenceResponse(
        @Schema(description = "Evidence id", example = "5a6b7c8d-9e0f-4a1b-8c2d-3e4f5a6b7c8d")
        UUID id,

        @Schema(description = "PROPOSAL for the event that led to the lesson, RECURRENCE for a later one", example = "RECURRENCE")
        LessonEvidenceKind kind,

        @Schema(description = "Where the event happened", example = "PR_REVIEW")
        LessonEvidenceSource source,

        @Schema(description = "Link to the event", example = "https://github.com/korurlabs/oba/pull/42#discussion_r1")
        String url,

        @Schema(description = "Plain text quoted from the event; render it as text, never as markdown or HTML",
                example = "Run the migration before you change the entity.")
        String excerpt,

        @Schema(description = "The user of the machine token that sent it")
        LessonReferenceResponse user,

        @Schema(description = "The Claude Code session that met the event; null when the session is not yours to read",
                nullable = true,
                example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        String claudeSessionId,

        @Schema(description = "When the evidence was recorded", example = "2026-10-25T09:00:00Z")
        Instant createdAt
) {
}
