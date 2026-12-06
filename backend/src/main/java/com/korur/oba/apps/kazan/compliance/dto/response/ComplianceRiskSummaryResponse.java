package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;

/**
 * A risk as a linked asset or vulnerability shows it, with the level of its score.
 */
@Schema(description = "Linked risk")
public record ComplianceRiskSummaryResponse(

        @Schema(description = "Risk id", example = "4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a")
        UUID id,

        @Schema(description = "Risk key", example = "RSK-07")
        String key,

        @Schema(description = "Risk title", example = "No single source of truth for critical infrastructure")
        String title,

        @Schema(description = "Level of the risk score", example = "CRITICAL")
        ComplianceRiskLevel level
) {
}
