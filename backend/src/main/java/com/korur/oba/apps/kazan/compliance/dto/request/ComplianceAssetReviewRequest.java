package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Request payload for reviewing one or more discovered assets at once, all or nothing.
 * IN_SCOPE needs the owner role and C/I/A unless every selected asset has them already;
 * LINKED needs the parent; IGNORED needs the reason; NEW undoes a review.
 */
@Schema(description = "Compliance asset review request")
public record ComplianceAssetReviewRequest(

        @Schema(description = "IDs of the discovered assets to review, 1 to 200")
        @NotEmpty(message = ComplianceDiscoveryConstant.REVIEW_ASSET_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceDiscoveryConstant.REVIEW_ASSET_IDS_MAX_SIZE,
                message = ComplianceDiscoveryConstant.REVIEW_ASSET_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceDiscoveryConstant.REVIEW_ASSET_ID_REQUIRED_MESSAGE) UUID> assetIds,

        @Schema(description = "The new discovery status", example = "IN_SCOPE")
        @NotNull(message = ComplianceDiscoveryConstant.REVIEW_STATUS_REQUIRED_MESSAGE)
        ComplianceAssetDiscoveryStatus discoveryStatus,

        @Schema(description = "Owner role for IN_SCOPE, set on every selected asset", nullable = true,
                example = "Kalseer Lead Engineer")
        @Size(max = ComplianceDiscoveryConstant.OWNER_ROLE_MAX_LENGTH,
                message = ComplianceDiscoveryConstant.OWNER_ROLE_SIZE_MESSAGE)
        String ownerRole,

        @Schema(description = "Confidentiality for IN_SCOPE", nullable = true, example = "HIGH")
        ComplianceAssetLevel confidentiality,

        @Schema(description = "Integrity for IN_SCOPE", nullable = true, example = "HIGH")
        ComplianceAssetLevel integrity,

        @Schema(description = "Availability for IN_SCOPE", nullable = true, example = "MEDIUM")
        ComplianceAssetLevel availability,

        @Schema(description = "The keyed, active asset the selected assets become part of, for LINKED",
                nullable = true)
        UUID partOfAssetId,

        @Schema(description = "Why the assets are outside the ISMS scope, for IGNORED", nullable = true,
                example = "dev sandbox, outside the ISMS scope")
        @Size(max = ComplianceDiscoveryConstant.REVIEW_NOTE_MAX_LENGTH,
                message = ComplianceDiscoveryConstant.REVIEW_NOTE_SIZE_MESSAGE)
        String reviewNote
) {
}
