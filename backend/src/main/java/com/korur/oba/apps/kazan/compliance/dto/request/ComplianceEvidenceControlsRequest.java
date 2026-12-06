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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;

/**
 * Purpose:
 * Carries the full set of controls an evidence item proves.
 *
 * Bigger picture:
 * Replaces the evidence item's control links in one write. An empty list unlinks
 * them all; duplicate IDs collapse.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param controlIds the IDs of controls of the organization; may be empty
 */
@Schema(description = "Evidence controls request")
public record ComplianceEvidenceControlsRequest(

        @Schema(description = "IDs of controls of the organization; may be empty", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceEvidenceConstant.CONTROL_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceEvidenceConstant.CONTROL_IDS_MAX_SIZE,
                message = ComplianceEvidenceConstant.CONTROL_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceEvidenceConstant.CONTROL_ID_REQUIRED_MESSAGE) UUID> controlIds
) {
}
