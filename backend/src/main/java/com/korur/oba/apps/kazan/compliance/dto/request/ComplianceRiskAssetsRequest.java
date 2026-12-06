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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;

/**
 * Purpose:
 * Carries the full set of assets a risk is a scenario on.
 *
 * Bigger picture:
 * Replaces the risk's asset links in one write. A risk needs at least one asset, so a
 * missing or empty list is refused (GEN_VAL_001), and every ID must be an asset of the
 * organization (KAZ_VAL_072); duplicate IDs collapse.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param assetIds the IDs of the assets the risk is about; at least one
 */
@Schema(description = "Risk assets request")
public record ComplianceRiskAssetsRequest(

        @Schema(description = "IDs of the assets the risk is a scenario on; at least one", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceRiskConstant.ASSET_IDS_REQUIRED_MESSAGE)
        @Size(min = 1, max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE,
                message = ComplianceRiskConstant.ASSET_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> assetIds
) {
}
