package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * A user connected to a voice channel.
 */
@Builder
@Schema(description = "User connected to a voice channel")
public record ChatVoiceParticipantResponse(

        @Schema(description = "User id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f",
                requiredMode = Schema.RequiredMode.REQUIRED)
        UUID userId,

        @Schema(description = "First name; null when the user gave none", example = "Ada", nullable = true)
        String firstName,

        @Schema(description = "Last name; null when the user gave none", example = "Lovelace", nullable = true)
        String lastName,

        @Schema(description = "When the user joined (UTC)", example = "2026-12-19T10:05:00Z",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Instant joinedAt
) {
}
