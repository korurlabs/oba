package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * An agent as a person picks it in Skills: its ID, which a start names, and the display name its runs show.
 */
@Builder
@Schema(description = "Agent by its ID and display name")
public record AgentRef(
        @Schema(description = "ID of the agent user", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID id,
        @Schema(description = "Display name of the agent", example = "Builder")
        String name
) {
}
