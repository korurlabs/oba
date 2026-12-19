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
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Returns one asset as a row of the asset inventory, with its derived criticality,
 * the risks that are scenarios on it and the controls that protect it.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/assets and the discovery review, built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper#toListResponse}.
 * A row carries the version, unlike the rows of other registers: a discovery review
 * changes many selected finds at once and must send each one's version back, which the
 * review table can only do from its rows. An edit screen still reads the asset's
 * {@link ComplianceAssetDetailResponse} first.
 * The last editor and the reviewer are sent as flat fields, all null once that user is
 * deleted, so a deleted user never breaks the read. A discovered asset that is not
 * IN_SCOPE has no key, number, owner, levels or criticality yet; its provider fields
 * are refreshed by every sync.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-19
 * @param id the asset ID
 * @param key the asset key, such as KAST-03, or null for a discovered asset never in scope
 * @param number the number the key is built from, or null when the key is
 * @param name the asset name
 * @param category the kind of asset
 * @param owner the member who owns the asset, or null for a discovered asset not yet in scope
 * @param ownerPositions the positions the owner holds in the organization, in the order of the position list;
 *        empty when none is set or the asset has no owner
 * @param supplier the Otak supplier that provides the asset, or null when it names none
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
 * @param missing whether the last complete sync of its source no longer returned the find
 * @param partOf the keyed asset it is part of when LINKED, with its criticality, or null
 * @param partCount how many LINKED finds are part of the asset
 * @param missingPartCount how many of those parts are missing
 * @param reviewNote why the asset is outside the ISMS scope when IGNORED, or null
 * @param reviewedAt when the asset was last reviewed, or null
 * @param reviewedById the ID of the admin who last reviewed it, or null
 * @param reviewedByFirstName the first name of that admin, or null
 * @param reviewedByLastName the last name of that admin, or null
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the asset was created
 * @param version the version to send with the next write of the asset, such as a review
 * @param updatedAt when the asset was last changed
 */
@Schema(description = "Asset list response")
public record ComplianceAssetListResponse(

        // The asset ID.
        @Schema(description = "Asset id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        // The asset key, such as KAST-03, or null for a discovered asset never in scope.
        @Schema(description = "Key, unique in the organization and never reused; null for a discovered "
                + "asset never reviewed IN_SCOPE", nullable = true, example = "KAST-03")
        String key,

        // The number the key is built from, or null when the key is.
        @Schema(description = "Number within the organization, from 1; null when the key is", nullable = true,
                example = "3")
        Integer number,

        // The asset name.
        @Schema(description = "Name", example = "AKS production cluster (Azure Kubernetes Service)")
        String name,

        // The kind of asset.
        @Schema(description = "Category", example = "INFRASTRUCTURE")
        ComplianceAssetCategory category,

        // The member who owns the asset, or null for a discovered asset not yet in scope.
        @Schema(description = "Owner, a member of the organization; null for a discovered asset not yet in scope",
                nullable = true)
        ComplianceAssetOwnerResponse owner,

        // The positions the owner holds in the organization, read from the owner's membership on every read.
        @Schema(description = "Positions the owner holds in the organization, in the order of the position list; "
                + "empty when none is set or the asset has no owner", nullable = false, example = "[\"CISO\"]")
        List<OrganizationMemberPosition> ownerPositions,

        // The Otak supplier that provides the asset, its name read from Otak on every read; null when it names none.
        @Schema(description = "Supplier, a supplier relation in Otak; null when the asset names none",
                nullable = true)
        ComplianceAssetSupplierResponse supplier,

        // Where the asset lives, or null.
        @Schema(description = "Location", nullable = true, example = "Azure West Europe")
        String location,

        // The confidentiality level, or null for a discovered asset not yet in scope.
        @Schema(description = "Confidentiality level", nullable = true, example = "HIGH")
        ComplianceAssetLevel confidentiality,

        // The integrity level, or null for a discovered asset not yet in scope.
        @Schema(description = "Integrity level", nullable = true, example = "HIGH")
        ComplianceAssetLevel integrity,

        // The availability level, or null for a discovered asset not yet in scope.
        @Schema(description = "Availability level", nullable = true, example = "HIGH")
        ComplianceAssetLevel availability,

        // The level derived from the three levels, or null while one of them is unset.
        @Schema(description = "Criticality, the median of the three levels; derived, never stored; null "
                + "while a level is", nullable = true, example = "HIGH")
        ComplianceAssetLevel criticality,

        // The description in Markdown, or null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Runs every production workload; the platform team manages it.")
        String description,

        // ACTIVE or RETIRED.
        @Schema(description = "Status", example = "ACTIVE")
        ComplianceAssetStatus status,

        // Why the asset was retired, or null while active.
        @Schema(description = "Why the asset was retired; null when active", nullable = true,
                example = "Replaced by the new cluster in North Europe")
        String retirementReason,

        // The risks that are scenarios on the asset.
        @Schema(description = "Risks that are scenarios on the asset, by risk number",
                example = "[{\"id\": \"4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a\", \"key\": \"KRSK-07\", \"title\": \"No "
                        + "single source of truth for critical infrastructure\", \"level\": \"CRITICAL\"}]")
        List<ComplianceRiskSummaryResponse> risks,

        // The controls that protect the asset.
        @Schema(description = "Controls that protect the asset, by control number",
                example = "[{\"id\": \"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\", \"key\": \"KCTL-51\", \"name\": "
                        + "\"Immutable database backups\", \"outcome\": \"PASS\"}]")
        List<ComplianceRequirementControlResponse> controls,

        // Where the asset comes from, MANUAL or a discovery connector.
        @Schema(description = "Where the asset comes from", example = "AZURE")
        ComplianceAssetSource source,

        // The review state of a discovered asset, or null for a MANUAL asset.
        @Schema(description = "Review state of a discovered asset; null for a MANUAL asset", nullable = true,
                example = "NEW")
        ComplianceAssetDiscoveryStatus discoveryStatus,

        // The kind of provider object, or null for a MANUAL asset.
        @Schema(description = "Kind of provider object; null for a MANUAL asset", nullable = true,
                example = "AZURE_AKS_CLUSTER")
        ComplianceAssetResourceType resourceType,

        // The provider's stable id, or null for a MANUAL asset.
        @Schema(description = "The provider's stable id; null for a MANUAL asset", nullable = true,
                example = "/subscriptions/0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d/resourcegroups/prod/providers/"
                        + "microsoft.containerservice/managedclusters/example-prod-aks")
        String externalId,

        // The provider's name, or null.
        @Schema(description = "The provider's name", nullable = true, example = "example-prod-aks")
        String resourceName,

        // The Azure subscription of the resource, or null.
        @Schema(description = "Azure subscription of the resource", nullable = true,
                example = "0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d")
        UUID subscriptionId,

        // The Azure resource group of the resource, or null.
        @Schema(description = "Azure resource group of the resource", nullable = true, example = "rg-example-prod")
        String resourceGroup,

        // The Azure region of the resource, or null.
        @Schema(description = "Azure region of the resource", nullable = true, example = "westeurope")
        String region,

        // The Azure tags, or GitHub topics as keys with empty values, or null.
        @Schema(description = "Azure tags, or GitHub topics as keys with empty values", nullable = true,
                example = "{\"environment\": \"production\", \"owner\": \"platform\"}")
        Map<String, String> tags,

        // A short provider detail, or null.
        @Schema(description = "Short provider detail", nullable = true, example = "private · archived")
        String detail,

        // When a sync first saw the asset, or null for a MANUAL asset.
        @Schema(description = "When a sync first saw it; null for a MANUAL asset", nullable = true,
                example = "2026-12-01T03:00:00Z")
        Instant firstSeenAt,

        // When a successful sync last saw the asset, or null for a MANUAL asset.
        @Schema(description = "When a successful sync last saw it; null for a MANUAL asset", nullable = true,
                example = "2026-12-07T03:00:00Z")
        Instant lastSeenAt,

        // Whether the last complete sync of its source no longer returned the find; never for a MANUAL asset.
        @Schema(description = "true when the find was last seen before the last successful sync of its source; "
                + "derived, never stored; always false for a MANUAL asset", example = "false")
        boolean missing,

        // The keyed asset it is part of when LINKED, or null.
        @Schema(description = "The keyed asset it is part of, when LINKED", nullable = true)
        ComplianceAssetSummaryResponse partOf,

        // How many LINKED finds are part of the asset.
        @Schema(description = "Number of LINKED finds that are part of the asset", example = "15")
        int partCount,

        // How many of those parts are missing.
        @Schema(description = "Number of its parts that are missing", example = "1")
        int missingPartCount,

        // Why the asset is outside the ISMS scope when IGNORED, or null.
        @Schema(description = "Why it is outside the ISMS scope, when IGNORED", nullable = true,
                example = "dev sandbox, outside the ISMS scope")
        String reviewNote,

        // When the asset was last reviewed, or null.
        @Schema(description = "When it was last reviewed (UTC)", nullable = true, example = "2026-12-07T09:30:00Z")
        Instant reviewedAt,

        // The ID of the admin who last reviewed it, or null.
        @Schema(description = "User id of the admin who last reviewed it", nullable = true,
                example = "5a6b7c8d-9e0f-4a1b-8c2d-3e4f5a6b7c8d")
        UUID reviewedById,

        // The first name of that admin, or null.
        @Schema(description = "First name of the admin who last reviewed it", nullable = true, example = "Ada")
        String reviewedByFirstName,

        // The last name of that admin, or null.
        @Schema(description = "Last name of the admin who last reviewed it", nullable = true, example = "Lovelace")
        String reviewedByLastName,

        // The ID of the last editor, or null.
        @Schema(description = "User id of the member who last saved it", nullable = true,
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID updatedById,

        // The first name of the last editor, or null.
        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        // The last name of the last editor, or null.
        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        // When the asset was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        // The optimistic locking counter a review or an edit sends back with its write.
        @Schema(description = "Version to send with the next change", example = "3")
        long version,

        // When the asset was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
