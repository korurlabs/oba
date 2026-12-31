package com.korur.oba.apps.skills.release.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The parent of a pack after a move, with the number of releases the move created.
 */
@Builder
@Schema(description = "The parent of a pack and the releases its move created")
public record PackParentResponse(
        @Schema(description = "The pack", example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
        UUID packId,

        @Schema(description = "The parent pack now; null for a root pack", nullable = true,
                example = "1b2c3d4e-5f60-4718-9a0b-1c2d3e4f5a6b")
        UUID parentPackId,

        @Schema(description = "Releases created, one per repository composing the pack or a pack below it whose "
                + "composition changed", example = "2")
        int releaseCount
) {
}
