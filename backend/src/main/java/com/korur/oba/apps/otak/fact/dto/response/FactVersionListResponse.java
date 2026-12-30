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
 * Shows one version of a fact in {@link FactListResponse}, with the people behind it and the moments of its decisions.
 *
 * Bigger picture:
 * A member sees who looks after a version, who proposed it and who decided on it. Agents cannot read the list, but
 * they do read {@link FactVersionResponse}, so the names of people are only here.
 *
 * A retired version without approvedAt was never approved. An empty approvedBy does not say that, as it is also empty
 * once the approver is removed from the database.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@Builder
@Schema(description = "Fact version with its people and decision moments")
public record FactVersionListResponse(
        @Schema(description = "Version id", example = "8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d")
        UUID id,
        @Schema(description = "Key of the fact", example = "SAMPLE-KEY-A")
        String key,
        @Schema(description = "Place of the version in the history of its fact, starting at 1", example = "1")
        int versionNumber,
        @Schema(description = "What the fact says", example = "Sample text")
        String text,
        @Schema(description = "Where the text comes from", example = "Sample source")
        String source,
        @Schema(description = "Last day the version holds (YYYY-MM-DD), a day in UTC", example = "2027-12-31")
        LocalDate endDate,
        @Schema(description = "Who may be told the fact", example = "INTERNAL")
        FactVisibility visibility,
        @Schema(description = "Where the version stands", example = "APPROVED")
        FactStatus status,
        @Schema(description = "Moment the version was proposed", example = "2026-12-27T09:00:00Z")
        Instant createdAt,
        @Schema(description = "Who looks after the content; null once that user is removed from the database",
                nullable = true)
        FactPersonResponse owner,
        @Schema(description = "Who proposed the version; null once that user is removed from the database",
                nullable = true)
        FactPersonResponse proposedBy,
        @Schema(description = "Who approved the version; null when it was never approved, or once that user is removed "
                + "from the database", nullable = true)
        FactPersonResponse approvedBy,
        @Schema(description = "Moment the version was approved, kept once it is retired; null when it was never "
                + "approved", nullable = true, example = "2026-12-28T09:00:00Z")
        Instant approvedAt,
        @Schema(description = "Who retired the version; null when it is not retired, or once that user is removed from "
                + "the database", nullable = true)
        FactPersonResponse retiredBy,
        @Schema(description = "Moment the version was retired; null unless the status is RETIRED", nullable = true,
                example = "2026-12-29T09:00:00Z")
        Instant retiredAt
) {
}
