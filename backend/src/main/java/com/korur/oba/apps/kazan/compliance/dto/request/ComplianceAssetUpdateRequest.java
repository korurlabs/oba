package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;

/**
 * Purpose:
 * Carries the new fields of an asset and the version they were edited against.
 *
 * Bigger picture:
 * An edit replaces what the client owns, so an absent optional text clears it; a
 * missing status keeps the current one. Key, number and criticality are never sent.
 * The version is the one the client read from the asset response: when the asset
 * changed since, the edit is refused with 409 and the stored version instead of
 * overwriting the newer change. A new asset is created through
 * {@link ComplianceAssetCreateRequest}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-16
 * @param name the asset name
 * @param category the kind of asset
 * @param ownerId the user id of the member who owns the asset; an active member of the organization (KAZ_VAL_105)
 * @param supplierId the relation id of the Otak supplier that provides the asset (KAZ_VAL_110); null clears it
 * @param location where the asset lives; optional
 * @param confidentiality the confidentiality level
 * @param integrity the integrity level
 * @param availability the availability level
 * @param description the description in Markdown; optional
 * @param status ACTIVE or RETIRED; null keeps the current status
 * @param retirementReason why the asset was retired; required when RETIRED, refused when ACTIVE
 * @param version the asset version the edit is based on
 */
@Schema(description = "Asset update request")
public record ComplianceAssetUpdateRequest(

        // Name the members know the asset by; stored stripped.
        @Schema(description = "Name", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "AKS production cluster (Azure Kubernetes Service)")
        @NotBlank(message = ComplianceAssetConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = ComplianceAssetConstant.NAME_MAX_LENGTH, message = ComplianceAssetConstant.NAME_SIZE_MESSAGE)
        String name,

        // Kind of asset, as the inventory groups it.
        @Schema(description = "Category", requiredMode = Schema.RequiredMode.REQUIRED, example = "INFRASTRUCTURE")
        @NotNull(message = ComplianceAssetConstant.CATEGORY_REQUIRED_MESSAGE)
        ComplianceAssetCategory category,

        // The member accountable for the asset's protection; an active member of the organization.
        @Schema(description = "User id of the owner, an active member of the organization (KAZ_VAL_105)",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        @NotNull(message = ComplianceAssetConstant.OWNER_ID_REQUIRED_MESSAGE)
        UUID ownerId,

        // The Otak supplier that provides the asset; optional, and null clears it.
        @Schema(description = "Relation id of the supplier, a SUPPLIER relation of the organization in Otak (KAZ_VAL_110); "
                + "null means none", nullable = true, example = "5a6b7c8d-9e0f-4a1b-8c2d-3e4f5a6b7c8d")
        UUID supplierId,

        // Where the asset lives; optional, a blank one is stored as null.
        @Schema(description = "Location", nullable = true, example = "Azure West Europe")
        @Size(max = ComplianceAssetConstant.LOCATION_MAX_LENGTH,
                message = ComplianceAssetConstant.LOCATION_SIZE_MESSAGE)
        String location,

        // Harm a disclosure would do; one of the three levels the criticality comes from.
        @Schema(description = "Confidentiality level", requiredMode = Schema.RequiredMode.REQUIRED, example = "HIGH")
        @NotNull(message = ComplianceAssetConstant.CONFIDENTIALITY_REQUIRED_MESSAGE)
        ComplianceAssetLevel confidentiality,

        // Harm an unwanted change would do; one of the three levels.
        @Schema(description = "Integrity level", requiredMode = Schema.RequiredMode.REQUIRED, example = "HIGH")
        @NotNull(message = ComplianceAssetConstant.INTEGRITY_REQUIRED_MESSAGE)
        ComplianceAssetLevel integrity,

        // Harm a loss of access would do; one of the three levels.
        @Schema(description = "Availability level", requiredMode = Schema.RequiredMode.REQUIRED, example = "HIGH")
        @NotNull(message = ComplianceAssetConstant.AVAILABILITY_REQUIRED_MESSAGE)
        ComplianceAssetLevel availability,

        // Optional detail in Markdown; a blank one is stored as null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Runs every production workload; the platform team manages it.")
        @Size(max = ComplianceAssetConstant.DESCRIPTION_MAX_LENGTH,
                message = ComplianceAssetConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // ACTIVE or RETIRED; null keeps the current status, so a text edit cannot retire the asset.
        @Schema(description = "Status; null keeps the current status", nullable = true, example = "ACTIVE")
        ComplianceAssetStatus status,

        // Why the asset was retired; required when RETIRED, refused when ACTIVE.
        @Schema(description = "Why the asset was retired; required when RETIRED, refused when ACTIVE", nullable = true,
                example = "Replaced by the new cluster in North Europe")
        @Size(max = ComplianceAssetConstant.RETIREMENT_REASON_MAX_LENGTH,
                message = ComplianceAssetConstant.RETIREMENT_REASON_SIZE_MESSAGE)
        String retirementReason,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The asset version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
