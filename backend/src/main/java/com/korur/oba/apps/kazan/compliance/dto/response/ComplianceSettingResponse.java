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
 * @updated 2026-12-08
 * @param controlKeyPrefix the key prefix of new controls
 * @param riskKeyPrefix the key prefix of new risks
 * @param assetKeyPrefix the key prefix of new assets
 * @param evidenceKeyPrefix the key prefix of new evidence
 * @param policyKeyPrefix the key prefix of new policies
 */
@Schema(description = "Compliance settings response")
public record ComplianceSettingResponse(

        // Prefix of the keys of controls created from now on.
        @Schema(description = "Key prefix of new controls", example = "KCTL")
        String controlKeyPrefix,

        // Prefix of the keys of risks created from now on.
        @Schema(description = "Key prefix of new risks", example = "KRSK")
        String riskKeyPrefix,

        // Prefix of the keys of assets created from now on.
        @Schema(description = "Key prefix of new assets", example = "KAST")
        String assetKeyPrefix,

        // Prefix of the keys of evidence created from now on.
        @Schema(description = "Key prefix of new evidence", example = "KEVD")
        String evidenceKeyPrefix,

        // Prefix of the keys of policies created from now on.
        @Schema(description = "Key prefix of new policies", example = "KPOL")
        String policyKeyPrefix
) {
}
