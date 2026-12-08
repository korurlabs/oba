package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Purpose:
 * Returns an asset as a linked risk or control shows it, with its derived criticality.
 *
 * Bigger picture:
 * Keeps the risk and control details light: enough to see what is at stake and to
 * open the asset, without the whole asset.
 *
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the asset ID
 * @param key the asset key, such as KAST-03
 * @param name the asset name
 * @param criticality the level derived from the asset's three levels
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
