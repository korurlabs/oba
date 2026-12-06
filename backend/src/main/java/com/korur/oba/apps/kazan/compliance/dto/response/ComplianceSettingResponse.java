package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Carries the key prefixes in force for new compliance items of an organization.
 *
 * Bigger picture:
 * Answered by the settings read and write. An organization that has saved none answers the default prefixes, so the
 * client never has to know them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param controlKeyPrefix the key prefix of new controls
 * @param riskKeyPrefix the key prefix of new risks
 * @param assetKeyPrefix the key prefix of new assets
 * @param evidenceKeyPrefix the key prefix of new evidence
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
