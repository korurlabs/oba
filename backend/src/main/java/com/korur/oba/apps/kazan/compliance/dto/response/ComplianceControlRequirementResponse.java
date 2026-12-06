package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Describes one requirement a control is linked to.
 *
 * Bigger picture:
 * Sent with a control so the control screen shows which framework requirements it
 * serves, across frameworks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the requirement ID
 * @param key the framework key, a slash and the code
 * @param code the code as the framework publishes it
 * @param title the short title
 */
@Schema(description = "Requirement linked to a control")
public record ComplianceControlRequirementResponse(

        @Schema(description = "Requirement id", example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID id,

        @Schema(description = "Key: framework key, slash and code", example = "ISO27001:2022/A.8.13")
        String key,

        @Schema(description = "Code as the framework publishes it", example = "A.8.13")
        String code,

        @Schema(description = "Short title", example = "Information backup")
        String title
) {
}
