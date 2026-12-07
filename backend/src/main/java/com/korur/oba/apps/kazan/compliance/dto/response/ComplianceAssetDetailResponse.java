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
 * Purpose:
 * Returns one asset with everything its edit form needs: the fields of the list row
 * ({@link ComplianceAssetListResponse}) and the version.
 *
 * Bigger picture:
 * Returned by GET and PUT /kazan/compliance/assets/{assetId} and POST /kazan/compliance/assets,
 * built by {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper#toDetailResponse}.
 * An edit screen sends the version back with its update
 * ({@link com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest}),
 * so a write against an asset that changed since is refused instead of overwriting
 * the newer change. An asset update carries no link list, so the detail carries no
 * ID list either. The last editor is sent as flat fields, all null once that user is
 * deleted, so a deleted user never breaks the read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the asset ID
 * @param key the asset key, such as KAST-03
 * @param number the number the key is built from
 * @param name the asset name
 * @param category the kind of asset
 * @param ownerRole the role that owns the asset
 * @param location where the asset lives, or null
 * @param confidentiality the confidentiality level
 * @param integrity the integrity level
 * @param availability the availability level
 * @param criticality the level derived from the three levels
 * @param description the description in Markdown, or null
 * @param status ACTIVE or RETIRED
 * @param retirementReason why the asset was retired, or null while active
 * @param risks the risks that are scenarios on the asset
 * @param controls the controls that protect the asset
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the asset was created
 * @param version the version to send with the next write of the asset
 * @param updatedAt when the asset was last changed
 */
@Schema(description = "Asset detail response")
public record ComplianceAssetDetailResponse(

        // The asset ID.
        @Schema(description = "Asset id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        // The asset key, such as KAST-03.
        @Schema(description = "Key, unique in the organization and never reused", example = "KAST-03")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "3")
        int number,

        // The asset name.
        @Schema(description = "Name", example = "AKS production cluster (Azure Kubernetes Service)")
        String name,

        // The kind of asset.
        @Schema(description = "Category", example = "INFRASTRUCTURE")
        ComplianceAssetCategory category,

        // The role that owns the asset.
        @Schema(description = "Owner, a role rather than a person", example = "Lead Engineer")
        String ownerRole,

        // Where the asset lives, or null.
        @Schema(description = "Location", nullable = true, example = "Azure West Europe")
        String location,

        // The confidentiality level.
        @Schema(description = "Confidentiality level", example = "HIGH")
        ComplianceAssetLevel confidentiality,

        // The integrity level.
        @Schema(description = "Integrity level", example = "HIGH")
        ComplianceAssetLevel integrity,

        // The availability level.
        @Schema(description = "Availability level", example = "HIGH")
        ComplianceAssetLevel availability,

        // The level derived from the three levels.
        @Schema(description = "Criticality, the median of the three levels; derived, never stored", example = "HIGH")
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

        // The optimistic locking counter the client sends back with its next write.
        @Schema(description = "Version to send with the next change", example = "3")
        long version,

        // When the asset was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
