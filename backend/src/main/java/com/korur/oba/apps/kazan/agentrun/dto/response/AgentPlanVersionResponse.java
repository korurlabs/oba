package com.korur.oba.apps.kazan.agentrun.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;

/**
 * The plan version a plan run just stored: its number, its digest and its state.
 */
@Schema(description = "Stored agent plan version")
public record AgentPlanVersionResponse(
        @Schema(description = "ID of the plan version", example = "7c6d5e4f-3a2b-4c1d-9e8f-7a6b5c4d3e2f")
        UUID id,
        @Schema(description = "Version number within the ticket, from 1", example = "2")
        Integer versionNumber,
        @Schema(description = "SHA-256 of the plan text, 64 lower-case hexadecimal characters",
                example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String sha256,
        @Schema(description = "State of the version; a new version is PROPOSED", example = "PROPOSED")
        AgentPlanState state
) {
}
