package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;

/**
 * Purpose:
 * Returns a risk as a linked asset or vulnerability shows it, with the level of its
 * score.
 *
 * Bigger picture:
 * Keeps the asset and vulnerability details light: enough to see how exposed the
 * asset or how serious the vulnerability is and to open the risk, without the whole
 * risk.
 *
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the risk ID
 * @param key the risk key, such as KRSK-07
 * @param title the risk title
 * @param level the level of the risk score
 */
@Schema(description = "Linked risk")
public record ComplianceRiskSummaryResponse(

        @Schema(description = "Risk id", example = "4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a")
        UUID id,

        @Schema(description = "Risk key", example = "KRSK-07")
        String key,

        @Schema(description = "Risk title", example = "No single source of truth for critical infrastructure")
        String title,

        @Schema(description = "Level of the risk score", example = "CRITICAL")
        ComplianceRiskLevel level
) {
}
