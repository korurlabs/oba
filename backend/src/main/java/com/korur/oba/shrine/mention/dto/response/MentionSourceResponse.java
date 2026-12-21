package com.korur.oba.shrine.mention.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * Purpose:
 * One entity that mentions the requested object, with the time the mention was recorded.
 *
 * Bigger picture:
 * The mentioned-in list holds only sources the caller can read; a source that is unreadable or deleted
 * is left out rather than shown without its label.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Builder
@Schema(description = "An entity that mentions the requested object")
public record MentionSourceResponse(

        @Schema(description = "The entity whose text holds the mention", requiredMode = Schema.RequiredMode.REQUIRED)
        MentionTargetResponse source,

        @Schema(description = "When the mention was recorded, ISO-8601 in UTC",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-20T09:00:00Z")
        Instant mentionedAt
) {
}
