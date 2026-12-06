package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * A control of the organization linked to a requirement, with its current outcome.
 */
@Schema(description = "Control linked to a requirement, an asset, a risk or evidence")
public record ComplianceRequirementControlResponse(

        @Schema(description = "Control id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        @Schema(description = "Control key", example = "KCTL-51")
        String key,

        @Schema(description = "Control name", example = "Immutable database backups")
        String name,

        @Schema(description = "Current outcome of the control", example = "PASS")
        ComplianceControlOutcome outcome
) {
}
