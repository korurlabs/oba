package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;

/**
 * Response payload for one asset, with its derived criticality, the risks that are
 * scenarios on it and the controls that protect it. The last editor and the reviewer are
 * sent as flat fields, all null once that user is deleted. A discovered asset that is not
 * IN_SCOPE has no key, number, owner, levels or criticality yet; its provider fields are
 * refreshed by every sync.
 */
@Schema(description = "Asset response")
public record ComplianceAssetResponse(

        @Schema(description = "Asset id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        @Schema(description = "Key, unique in the organization and never reused; null for a discovered "
                + "asset never reviewed IN_SCOPE", nullable = true, example = "BM-03")
        String key,

        @Schema(description = "Number within the organization, from 1; null when the key is", nullable = true,
                example = "3")
        Integer number,

        @Schema(description = "Name", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "AKS production cluster (Azure Kubernetes Service)")
        String name,

        @Schema(description = "Category", requiredMode = Schema.RequiredMode.REQUIRED, example = "INFRASTRUCTURE")
        ComplianceAssetCategory category,

        @Schema(description = "Owner, a role rather than a person; null for a discovered asset not yet in scope",
                nullable = true, example = "Kalseer Lead Engineer")
        String ownerRole,

        @Schema(description = "Location", nullable = true, example = "Azure West Europe")
        String location,

        @Schema(description = "Confidentiality level", nullable = true, example = "HIGH")
        ComplianceAssetLevel confidentiality,

        @Schema(description = "Integrity level", nullable = true, example = "HIGH")
        ComplianceAssetLevel integrity,

        @Schema(description = "Availability level", nullable = true, example = "HIGH")
        ComplianceAssetLevel availability,

        @Schema(description = "Criticality, the median of the three levels; derived, never stored; null "
                + "while a level is", nullable = true, example = "HIGH")
        ComplianceAssetLevel criticality,

        @Schema(description = "Description, Markdown", nullable = true)
        String description,

        @Schema(description = "Status", requiredMode = Schema.RequiredMode.REQUIRED, example = "ACTIVE")
        ComplianceAssetStatus status,

        @Schema(description = "Why the asset was retired; null when active", nullable = true)
        String retirementReason,

        @Schema(description = "Risks that are scenarios on the asset, by risk number",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<ComplianceAssetRiskResponse> risks,

        @Schema(description = "Controls that protect the asset, by control number",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<ComplianceRequirementControlResponse> controls,

        @Schema(description = "Where the asset comes from", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "AZURE")
        ComplianceAssetSource source,

        @Schema(description = "Review state of a discovered asset; null for a MANUAL asset", nullable = true,
                example = "NEW")
        ComplianceAssetDiscoveryStatus discoveryStatus,

        @Schema(description = "Kind of provider object; null for a MANUAL asset", nullable = true,
                example = "AZURE_AKS_CLUSTER")
        ComplianceAssetResourceType resourceType,

        @Schema(description = "The provider's stable id; null for a MANUAL asset", nullable = true,
                example = "/subscriptions/0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d/resourcegroups/prod/providers/"
                        + "microsoft.containerservice/managedclusters/sensey-prod-aks")
        String externalId,

        @Schema(description = "The provider's name", nullable = true, example = "sensey-prod-aks")
        String resourceName,

        @Schema(description = "Azure subscription of the resource", nullable = true)
        UUID subscriptionId,

        @Schema(description = "Azure resource group of the resource", nullable = true, example = "rg-sensey-prod")
        String resourceGroup,

        @Schema(description = "Azure region of the resource", nullable = true, example = "westeurope")
        String region,

        @Schema(description = "Azure tags, or GitHub topics as keys with empty values", nullable = true)
        Map<String, String> tags,

        @Schema(description = "Short provider detail", nullable = true, example = "private · archived")
        String detail,

        @Schema(description = "When a sync first saw it; null for a MANUAL asset", nullable = true)
        Instant firstSeenAt,

        @Schema(description = "When a successful sync last saw it; null for a MANUAL asset", nullable = true)
        Instant lastSeenAt,

        @Schema(description = "Id of the keyed asset it is part of, when LINKED", nullable = true)
        UUID partOfAssetId,

        @Schema(description = "Key of the keyed asset it is part of, when LINKED", nullable = true, example = "BM-03")
        String partOfAssetKey,

        @Schema(description = "Name of the keyed asset it is part of, when LINKED", nullable = true)
        String partOfAssetName,

        @Schema(description = "Why it is outside the ISMS scope, when IGNORED", nullable = true)
        String reviewNote,

        @Schema(description = "When it was last reviewed (UTC)", nullable = true)
        Instant reviewedAt,

        @Schema(description = "User id of the admin who last reviewed it", nullable = true)
        UUID reviewedById,

        @Schema(description = "First name of the admin who last reviewed it", nullable = true, example = "Ada")
        String reviewedByFirstName,

        @Schema(description = "Last name of the admin who last reviewed it", nullable = true, example = "Lovelace")
        String reviewedByLastName,

        @Schema(description = "User id of the member who last saved it", nullable = true)
        UUID updatedById,

        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        @Schema(description = "Creation time (UTC)", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        @Schema(description = "Last update time (UTC)", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
