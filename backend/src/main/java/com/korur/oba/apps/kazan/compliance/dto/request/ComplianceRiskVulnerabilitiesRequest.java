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
 * Request payload for replacing the vulnerabilities that make a risk more likely.
 * An empty list unlinks them all; duplicate IDs collapse.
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
