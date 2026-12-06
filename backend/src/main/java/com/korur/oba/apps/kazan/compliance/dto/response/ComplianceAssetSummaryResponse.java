package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * An asset as a linked risk or control shows it, with its derived criticality.
 */
@Schema(description = "Linked asset")
public record ComplianceAssetSummaryResponse(

        @Schema(description = "Asset id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        @Schema(description = "Asset key", example = "KAST-03")
        String key,

        @Schema(description = "Asset name", example = "AKS production cluster (Azure Kubernetes Service)")
        String name,

        @Schema(description = "Criticality, the median of confidentiality, integrity and availability",
                example = "HIGH")
        ComplianceAssetLevel criticality
) {
}
