package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Readiness of an organization for a framework: the requirements counted by
 * derived status and the readiness percentage, (MET + half of PARTIAL) over the
 * applicable requirements, rounded half up. Zero applicable requirements give 0
 * with applicableCount 0, which clients show as no value rather than 0 %.
 */
@Schema(description = "Readiness of the organization for a framework")
public record ComplianceReadinessResponse(

        @Schema(description = "Requirements of the framework", example = "93")
        int requirementCount,

        @Schema(description = "Requirements that apply: every status but NOT_APPLICABLE", example = "88")
        int applicableCount,

        @Schema(description = "Requirements set as not applicable", example = "5")
        int notApplicableCount,

        @Schema(description = "Requirements with status MET", example = "40")
        int metCount,

        @Schema(description = "Requirements with status PARTIAL", example = "12")
        int partialCount,

        @Schema(description = "Requirements with status NOT_MET", example = "6")
        int notMetCount,

        @Schema(description = "Requirements with status UNKNOWN", example = "10")
        int unknownCount,

        @Schema(description = "Requirements with status GAP", example = "20")
        int gapCount,

        @Schema(description = "Readiness, 0 to 100", example = "52")
        int readinessPercentage
) {
}
