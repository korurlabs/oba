package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * States the readiness of an organization for a framework: the requirements
 * counted by derived status and the readiness percentage.
 *
 * Bigger picture:
 * The percentage is (IMPLEMENTED + half of PARTIALLY_IMPLEMENTED) over the
 * applicable requirements, rounded half up, as
 * {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator}
 * computes it. Zero applicable requirements give 0 with applicableCount 0, which
 * clients show as no value rather than 0 %.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param requirementCount the requirements of the framework
 * @param applicableCount the requirements that apply: every status but NOT_APPLICABLE
 * @param notApplicableCount the requirements with status NOT_APPLICABLE
 * @param implementedCount the requirements with status IMPLEMENTED
 * @param partiallyImplementedCount the requirements with status PARTIALLY_IMPLEMENTED
 * @param notImplementedCount the requirements with status NOT_IMPLEMENTED
 * @param readinessPercentage the readiness, 0 to 100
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
