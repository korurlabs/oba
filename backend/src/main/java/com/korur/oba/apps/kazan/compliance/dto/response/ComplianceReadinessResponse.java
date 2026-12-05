package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Readiness of an organization for a framework: the requirements counted by
 * derived status and the readiness percentage, (IMPLEMENTED + half of
 * PARTIALLY_IMPLEMENTED) over the applicable requirements, rounded half up. Zero
 * applicable requirements give 0 with applicableCount 0, which clients show as no
 * value rather than 0 %.
 */
@Schema(description = "Readiness of the organization for a framework")
public record ComplianceReadinessResponse(

        @Schema(description = "Requirements of the framework", example = "93")
        int requirementCount,

        @Schema(description = "Requirements that apply: every status but NOT_APPLICABLE", example = "88")
        int applicableCount,

        @Schema(description = "Requirements with status NOT_APPLICABLE", example = "5")
        int notApplicableCount,

        @Schema(description = "Requirements with status IMPLEMENTED", example = "40")
        int implementedCount,

        @Schema(description = "Requirements with status PARTIALLY_IMPLEMENTED", example = "12")
        int partiallyImplementedCount,

        @Schema(description = "Requirements with status NOT_IMPLEMENTED", example = "36")
        int notImplementedCount,

        @Schema(description = "Readiness, 0 to 100", example = "52")
        int readinessPercentage
) {
}
