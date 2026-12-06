package com.korur.oba.apps.kaya.lesson.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

@Schema(description = "The evidence a machine added")
public record LessonEvidenceCreatedResponse(
        @Schema(description = "Evidence id", example = "5a6b7c8d-9e0f-4a1b-8c2d-3e4f5a6b7c8d")
        UUID id
) {
}
