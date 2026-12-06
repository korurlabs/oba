package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Response payload for the compliance settings of an organization. An
 * organization that has saved none answers the default prefixes.
 */
@Schema(description = "Compliance settings response")
public record ComplianceSettingResponse(

        @Schema(description = "Key prefix of new controls", example = "KCTL")
        String controlKeyPrefix,

        @Schema(description = "Key prefix of new risks", example = "KRSK")
        String riskKeyPrefix,

        @Schema(description = "Key prefix of new assets", example = "KAST")
        String assetKeyPrefix,

        @Schema(description = "Key prefix of new evidence", example = "KEVD")
        String evidenceKeyPrefix
) {
}
