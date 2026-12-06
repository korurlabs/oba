package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;

/**
 * Request payload for replacing the assets a control protects. An empty list
 * unlinks them all; duplicate IDs collapse.
 */
@Schema(description = "Control assets request")
public record ComplianceControlAssetsRequest(

        @Schema(description = "IDs of assets of the organization; may be empty", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceAssetConstant.ASSET_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceAssetConstant.ASSET_IDS_MAX_SIZE, message = ComplianceAssetConstant.ASSET_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceAssetConstant.ASSET_ID_REQUIRED_MESSAGE) UUID> assetIds
) {
}
