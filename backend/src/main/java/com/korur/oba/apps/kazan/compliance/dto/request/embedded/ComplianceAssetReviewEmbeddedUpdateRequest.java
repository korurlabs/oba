package com.korur.oba.apps.kazan.compliance.dto.request.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;

/**
 * Purpose:
 * Names one discovered asset of a review and the version the reviewer read.
 *
 * Bigger picture:
 * A review changes many finds at once, and each find may have been changed by another
 * admin or reviewed again since the review table was loaded. Each selected find
 * carries the version of its row in {@link com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse},
 * so a stale one refuses the whole review with 409 and the stored version instead of
 * overwriting the newer change. Part of {@link ComplianceAssetReviewUpdateRequest}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 * @param assetId the ID of the discovered asset to review
 * @param version the asset version the review is based on
 */
@Schema(description = "One asset of a compliance asset review")
public record ComplianceAssetReviewEmbeddedUpdateRequest(

        // The discovered asset to review.
        @Schema(description = "ID of the discovered asset", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        @NotNull(message = ComplianceDiscoveryConstant.REVIEW_ASSET_ID_REQUIRED_MESSAGE)
        UUID assetId,

        // The version the reviewer read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The asset version the review is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
