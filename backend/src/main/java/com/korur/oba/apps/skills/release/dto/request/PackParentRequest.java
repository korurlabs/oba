package com.korur.oba.apps.skills.release.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The parent a pack moves under; null moves it to the root.
 */
@Schema(description = "The new parent of the pack")
public record PackParentRequest(
        @Schema(description = "The new parent pack, of the same organization; null makes the pack a root pack",
                nullable = true, example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
        UUID parentPackId
) {
}
