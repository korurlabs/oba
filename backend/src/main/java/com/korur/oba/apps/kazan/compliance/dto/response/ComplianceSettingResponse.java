package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Returns the compliance settings of an organization.
 *
 * Bigger picture:
 * The clients show the prefix beside the control keys and in the settings form. An
 * organization that has saved none answers the default prefix.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param controlKeyPrefix the key prefix of new controls
 */
@Schema(description = "Compliance settings response")
public record ComplianceSettingResponse(

        // Prefix of the keys of controls created from now on.
        @Schema(description = "Key prefix of new controls", example = "KCTL")
        String controlKeyPrefix
) {
}
