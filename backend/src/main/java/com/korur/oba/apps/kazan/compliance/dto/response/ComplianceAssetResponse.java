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
 * Purpose:
 * Returns one asset with its derived criticality, the risks that are scenarios on it
 * and the controls that protect it.
 *
 * Bigger picture:
 * Feeds the asset inventory, the asset detail and the discovery review. The last editor
 * and the reviewer are sent as flat fields, all null once that user is deleted, so a
 * deleted user never breaks the read. A discovered asset that is not IN_SCOPE has no
 * key, number, owner, levels or criticality yet; its provider fields are refreshed by
 * every sync.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the asset ID
 * @param key the asset key, such as KAST-03, or null for a discovered asset never in scope
 * @param number the number the key is built from, or null when the key is
 * @param name the asset name
 * @param category the kind of asset
 * @param ownerRole the role that owns the asset, or null for a discovered asset not yet in scope
 * @param location where the asset lives, or null
 * @param confidentiality the confidentiality level, or null
 * @param integrity the integrity level, or null
 * @param availability the availability level, or null
 * @param criticality the level derived from the three levels, or null while a level is
 * @param description the description in Markdown, or null
 * @param status ACTIVE or RETIRED
 * @param retirementReason why the asset was retired, or null while active
 * @param risks the risks that are scenarios on the asset
 * @param controls the controls that protect the asset
 * @param source where the asset comes from, MANUAL or a discovery connector
 * @param discoveryStatus the review state of a discovered asset, or null for a MANUAL asset
 * @param resourceType the kind of provider object, or null for a MANUAL asset
 * @param externalId the provider's stable id, or null for a MANUAL asset
 * @param resourceName the provider's name, or null
 * @param subscriptionId the Azure subscription of the resource, or null
 * @param resourceGroup the Azure resource group of the resource, or null
 * @param region the Azure region of the resource, or null
 * @param tags the Azure tags, or GitHub topics as keys with empty values, or null
 * @param detail a short provider detail, or null
 * @param firstSeenAt when a sync first saw the asset, or null for a MANUAL asset
 * @param lastSeenAt when a successful sync last saw the asset, or null for a MANUAL asset
 * @param partOfAssetId the ID of the keyed asset it is part of when LINKED, or null
 * @param partOfAssetKey the key of the keyed asset it is part of when LINKED, or null
 * @param partOfAssetName the name of the keyed asset it is part of when LINKED, or null
 * @param reviewNote why the asset is outside the ISMS scope when IGNORED, or null
 * @param reviewedAt when the asset was last reviewed, or null
 * @param reviewedById the ID of the admin who last reviewed it, or null
 * @param reviewedByFirstName the first name of that admin, or null
 * @param reviewedByLastName the last name of that admin, or null
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the asset was created
 * @param updatedAt when the asset was last changed
 */
@Schema(description = "Asset response")
public record ComplianceAssetResponse(

        @Schema(description = "Asset id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        @Schema(description = "Key, unique in the organization and never reused; null for a discovered "
                + "asset never reviewed IN_SCOPE", nullable = true, example = "KAST-03")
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
                nullable = true, example = "Lead Engineer")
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
        List<ComplianceRiskSummaryResponse> risks,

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

        @Schema(description = "Key of the keyed asset it is part of, when LINKED", nullable = true, example = "KAST-03")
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
