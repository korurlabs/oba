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
 * Carries the full set of vulnerabilities that make a risk more likely.
 *
 * Bigger picture:
 * Replaces the risk's vulnerability links in one write. An empty list unlinks them
 * all; duplicate IDs collapse.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param vulnerabilityIds the IDs of live vulnerabilities of the organization; may be empty
 */
@Schema(description = "Risk vulnerabilities request")
public record ComplianceRiskVulnerabilitiesRequest(

        @Schema(description = "IDs of live vulnerabilities of the organization; may be empty", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceRiskConstant.LINK_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE, message = ComplianceRiskConstant.LINK_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> vulnerabilityIds
) {
}
