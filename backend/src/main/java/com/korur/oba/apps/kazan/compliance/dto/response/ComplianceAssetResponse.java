package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;

/**
 * Response payload for one asset, with its derived criticality, the risks that are
 * scenarios on it and the controls that protect it. The last editor is sent as flat
 * fields, all null once that user is deleted.
 */
@Schema(description = "Asset response")
public record ComplianceAssetResponse(

        @Schema(description = "Asset id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        @Schema(description = "Key, unique in the organization and never reused", example = "BM-03")
        String key,

        @Schema(description = "Number within the organization, from 1", example = "3")
        int number,

        @Schema(description = "Name", example = "AKS production cluster (Azure Kubernetes Service)")
        String name,

        @Schema(description = "Category", example = "INFRASTRUCTURE")
        ComplianceAssetCategory category,

        @Schema(description = "Owner, a role rather than a person", example = "Lead Engineer")
        String ownerRole,

        @Schema(description = "Location", nullable = true, example = "Azure West Europe")
        String location,

        @Schema(description = "Confidentiality level", example = "HIGH")
        ComplianceAssetLevel confidentiality,

        @Schema(description = "Integrity level", example = "HIGH")
        ComplianceAssetLevel integrity,

        @Schema(description = "Availability level", example = "HIGH")
        ComplianceAssetLevel availability,

        @Schema(description = "Criticality, the median of the three levels; derived, never stored; null "
                + "while a level is", nullable = true, example = "HIGH")
        ComplianceAssetLevel criticality,

        @Schema(description = "Description, Markdown", nullable = true)
        String description,

        @Schema(description = "Status", example = "ACTIVE")
        ComplianceAssetStatus status,

        @Schema(description = "Why the asset was retired; null when active", nullable = true)
        String retirementReason,

        @Schema(description = "Risks that are scenarios on the asset, by risk number")
        List<ComplianceRiskSummaryResponse> risks,

        @Schema(description = "Controls that protect the asset, by control number")
        List<ComplianceRequirementControlResponse> controls,

        @Schema(description = "User id of the member who last saved it", nullable = true)
        UUID updatedById,

        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        @Schema(description = "Creation time (UTC)", example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
