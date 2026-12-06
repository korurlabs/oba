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
 * all; duplicate IDs collapse. The version is the one the client read from the risk
 * response: when the risk changed since, the write is refused with 409 and the stored
 * version instead of overwriting the newer change.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param vulnerabilityIds the IDs of live vulnerabilities of the organization; may be empty
 * @param version the risk version the write is based on
 */
@Schema(description = "Risk vulnerabilities request")
public record ComplianceRiskVulnerabilitiesRequest(

        // Live vulnerabilities of the organization that make the risk more likely; may be empty to unlink all.
        @Schema(description = "IDs of live vulnerabilities of the organization; may be empty", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceRiskConstant.LINK_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE, message = ComplianceRiskConstant.LINK_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> vulnerabilityIds,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The risk version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
