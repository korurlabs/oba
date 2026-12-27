package com.korur.oba.apps.otak.fact.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Shows one fact with all its versions: proposed, approved and retired.
 *
 * Bigger picture:
 * An administrator sees the whole history of a fact in one answer, without a request per fact. Ended is not a status:
 * an approved version whose endDate is past has ended.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Builder
@Schema(description = "Fact with all its versions")
public record FactListResponse(
        @Schema(description = "Fact id", example = "3f6b2a1c-7d8e-4f90-a1b2-c3d4e5f60718")
        UUID id,
        @Schema(description = "Key of the fact", example = "SAMPLE-KEY-A")
        String key,
        @Schema(description = "All versions of the fact in every status, highest version number first")
        List<FactVersionResponse> versions
) {
}
