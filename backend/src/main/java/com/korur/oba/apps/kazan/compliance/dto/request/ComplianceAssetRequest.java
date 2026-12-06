package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;

/**
 * Purpose:
 * Carries the fields to create an asset or to replace them.
 *
 * Bigger picture:
 * Feeds the asset inventory. Key and number are handed out on create and never sent;
 * the criticality is derived from the three levels, so it is not sent either. Texts are
 * stored stripped, a blank optional text as null.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param name the asset name
 * @param category the kind of asset
 * @param ownerRole the role that owns the asset, a role rather than a person
 * @param location where the asset lives; optional
 * @param confidentiality the confidentiality level
 * @param integrity the integrity level
 * @param availability the availability level
 * @param description the description in Markdown; optional
 * @param status ACTIVE or RETIRED; null means ACTIVE on create and no change on update
 * @param retirementReason why the asset was retired; required when RETIRED, refused when ACTIVE
 */
@Schema(description = "Asset request")
public record ComplianceAssetRequest(

        @Schema(description = "Name", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "AKS production cluster (Azure Kubernetes Service)")
        @NotBlank(message = ComplianceAssetConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = ComplianceAssetConstant.NAME_MAX_LENGTH, message = ComplianceAssetConstant.NAME_SIZE_MESSAGE)
        String name,

        @Schema(description = "Category", requiredMode = Schema.RequiredMode.REQUIRED, example = "INFRASTRUCTURE")
        @NotNull(message = ComplianceAssetConstant.CATEGORY_REQUIRED_MESSAGE)
        ComplianceAssetCategory category,

        @Schema(description = "Owner, a role rather than a person", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Lead Engineer")
        @NotBlank(message = ComplianceAssetConstant.OWNER_ROLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceAssetConstant.OWNER_ROLE_MAX_LENGTH,
                message = ComplianceAssetConstant.OWNER_ROLE_SIZE_MESSAGE)
        String ownerRole,

        @Schema(description = "Location", nullable = true, example = "Azure West Europe")
        @Size(max = ComplianceAssetConstant.LOCATION_MAX_LENGTH,
                message = ComplianceAssetConstant.LOCATION_SIZE_MESSAGE)
        String location,

        @Schema(description = "Confidentiality level", requiredMode = Schema.RequiredMode.REQUIRED, example = "HIGH")
        @NotNull(message = ComplianceAssetConstant.CONFIDENTIALITY_REQUIRED_MESSAGE)
        ComplianceAssetLevel confidentiality,

        @Schema(description = "Integrity level", requiredMode = Schema.RequiredMode.REQUIRED, example = "HIGH")
        @NotNull(message = ComplianceAssetConstant.INTEGRITY_REQUIRED_MESSAGE)
        ComplianceAssetLevel integrity,

        @Schema(description = "Availability level", requiredMode = Schema.RequiredMode.REQUIRED, example = "HIGH")
        @NotNull(message = ComplianceAssetConstant.AVAILABILITY_REQUIRED_MESSAGE)
        ComplianceAssetLevel availability,

        @Schema(description = "Description, Markdown", nullable = true)
        @Size(max = ComplianceAssetConstant.DESCRIPTION_MAX_LENGTH,
                message = ComplianceAssetConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        @Schema(description = "Status; null means ACTIVE on create and keeps the current status on update",
                nullable = true, example = "ACTIVE")
        ComplianceAssetStatus status,

        @Schema(description = "Why the asset was retired; required when RETIRED, refused when ACTIVE", nullable = true)
        @Size(max = ComplianceAssetConstant.RETIREMENT_REASON_MAX_LENGTH,
                message = ComplianceAssetConstant.RETIREMENT_REASON_SIZE_MESSAGE)
        String retirementReason
) {
}
