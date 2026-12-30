package com.korur.oba.apps.otak.fact.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;

/**
 * Purpose:
 * Shows the valid version of a public fact to whoever prepares public content, without the source of its text.
 *
 * Bigger picture:
 * The source of a public fact can still be internal. This response has no field for it, so what is read for public
 * content cannot carry it. Every other read includes the source: {@link FactVersionResponse} for one key and
 * {@link FactVersionListResponse} for the list.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@Builder
@Schema(description = "Fact version for public content")
public record FactVersionPublicResponse(
        @Schema(description = "Version id", example = "8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d")
        UUID id,
        @Schema(description = "Key of the fact", example = "SAMPLE-KEY-A")
        String key,
        @Schema(description = "Place of the version in the history of its fact, starting at 1", example = "1")
        int versionNumber,
        @Schema(description = "What the fact says", example = "Sample text")
        String text,
        @Schema(description = "Last day the version holds (YYYY-MM-DD), a day in UTC", example = "2027-12-31")
        LocalDate endDate,
        @Schema(description = "Who may be told the fact", example = "PUBLIC")
        FactVisibility visibility,
        @Schema(description = "Where the version stands", example = "APPROVED")
        FactStatus status,
        @Schema(description = "Moment the version was proposed", example = "2026-12-27T09:00:00Z")
        Instant createdAt
) {
}
