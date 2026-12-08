package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.embedded.ComplianceAssetReviewEmbeddedUpdateRequest;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Purpose:
 * Carries a review of one or more discovered assets at once, all or nothing.
 * IN_SCOPE needs the owner role and C/I/A unless every selected asset has them already;
 * LINKED needs the parent; IGNORED needs the reason; NEW undoes a review.
 *
 * Bigger picture:
 * Each selected asset comes with the version the reviewer read
 * ({@link ComplianceAssetReviewEmbeddedUpdateRequest}), so a find that changed since the review
 * table was loaded refuses the whole review with 409 instead of being overwritten.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param assets the discovered assets to review with the versions they are based on, 1 to 200
 * @param discoveryStatus the new discovery status
 * @param ownerRole the owner role for IN_SCOPE, set on every selected asset, or null
 * @param confidentiality the confidentiality for IN_SCOPE, or null
 * @param integrity the integrity for IN_SCOPE, or null
 * @param availability the availability for IN_SCOPE, or null
 * @param partOfAssetId the keyed, active asset the selected assets become part of, for LINKED, or null
 * @param reviewNote why the assets are outside the ISMS scope, for IGNORED, or null
 */
@Schema(description = "Compliance asset review request")
public record ComplianceAssetReviewUpdateRequest(

        // The discovered assets to review, each with the version the reviewer read.
        @Schema(description = "Discovered assets to review with the versions they are based on, 1 to 200",
                example = "[{\"assetId\": \"3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f\", \"version\": 3}]")
        @NotEmpty(message = ComplianceDiscoveryConstant.REVIEW_ASSET_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceDiscoveryConstant.REVIEW_ASSET_IDS_MAX_SIZE,
                message = ComplianceDiscoveryConstant.REVIEW_ASSET_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceDiscoveryConstant.REVIEW_ASSET_REQUIRED_MESSAGE)
                @Valid ComplianceAssetReviewEmbeddedUpdateRequest> assets,

        // The new discovery status.
        @Schema(description = "The new discovery status", example = "IN_SCOPE")
        @NotNull(message = ComplianceDiscoveryConstant.REVIEW_STATUS_REQUIRED_MESSAGE)
        ComplianceAssetDiscoveryStatus discoveryStatus,

        // The owner role for IN_SCOPE, set on every selected asset.
        @Schema(description = "Owner role for IN_SCOPE, set on every selected asset", nullable = true,
                example = "Lead Engineer")
        @Size(max = ComplianceDiscoveryConstant.OWNER_ROLE_MAX_LENGTH,
                message = ComplianceDiscoveryConstant.OWNER_ROLE_SIZE_MESSAGE)
        String ownerRole,

        // The confidentiality for IN_SCOPE; null keeps the asset's own.
        @Schema(description = "Confidentiality for IN_SCOPE", nullable = true, example = "HIGH")
        ComplianceAssetLevel confidentiality,

        // The integrity for IN_SCOPE; null keeps the asset's own.
        @Schema(description = "Integrity for IN_SCOPE", nullable = true, example = "HIGH")
        ComplianceAssetLevel integrity,

        // The availability for IN_SCOPE; null keeps the asset's own.
        @Schema(description = "Availability for IN_SCOPE", nullable = true, example = "MEDIUM")
        ComplianceAssetLevel availability,

        // The parent for LINKED.
        @Schema(description = "The keyed, active asset the selected assets become part of, for LINKED",
                nullable = true, example = "7e8f9a0b-1c2d-4e3f-8a4b-5c6d7e8f9a0b")
        UUID partOfAssetId,

        // The reason for IGNORED.
        @Schema(description = "Why the assets are outside the ISMS scope, for IGNORED", nullable = true,
                example = "dev sandbox, outside the ISMS scope")
        @Size(max = ComplianceDiscoveryConstant.REVIEW_NOTE_MAX_LENGTH,
                message = ComplianceDiscoveryConstant.REVIEW_NOTE_SIZE_MESSAGE)
        String reviewNote
) {
}
