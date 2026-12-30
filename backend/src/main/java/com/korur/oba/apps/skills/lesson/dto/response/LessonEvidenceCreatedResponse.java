package com.korur.oba.apps.skills.lesson.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The answer to a recurrence a machine records with
 * {@link com.korur.oba.apps.skills.lesson.service.LessonService#addEvidence}. Only the id comes back: the
 * checkout already holds what it sent, and the excerpt is for reviewers in the web app, never for the
 * session that sent it.
 */
@Builder
@Schema(description = "The evidence a machine added")
public record LessonEvidenceCreatedResponse(
        @Schema(description = "Evidence id", example = "5a6b7c8d-9e0f-4a1b-8c2d-3e4f5a6b7c8d")
        UUID id
) {
}
