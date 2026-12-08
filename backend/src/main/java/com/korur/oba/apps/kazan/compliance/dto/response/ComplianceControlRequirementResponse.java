package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Describes one requirement a risk relates to, the nested requirement part of
 * {@link ComplianceRiskListResponse} and {@link ComplianceRiskDetailResponse}.
 *
 * Bigger picture:
 * Returned inside the risks of GET /kazan/compliance/risks, POST /kazan/compliance/risks
 * and PUT /kazan/compliance/risks/{riskId}, so the risk screen shows the framework
 * requirements a risk relates to, across frameworks, with their code and title. Built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the requirement ID
 * @param key the framework key, a slash and the code
 * @param code the code as the framework publishes it
 * @param title the short title
 */
@Schema(description = "Requirement linked to a risk")
public record ComplianceControlRequirementResponse(

        // Unique ID of the requirement, the value a client sends to link or unlink it.
        @Schema(description = "Requirement id", example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID id,

        // Unique key built from the framework key and the code, such as ISO27001:2022/A.8.13.
        @Schema(description = "Key: framework key, slash and code", example = "ISO27001:2022/A.8.13")
        String key,

        // The code the framework itself prints, such as A.8.13.
        @Schema(description = "Code as the framework publishes it", example = "A.8.13")
        String code,

        // Short title of the requirement, shown next to the code.
        @Schema(description = "Short title", example = "Information backup")
        String title
) {
}
