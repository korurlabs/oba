package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A requirement a control is linked to.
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
