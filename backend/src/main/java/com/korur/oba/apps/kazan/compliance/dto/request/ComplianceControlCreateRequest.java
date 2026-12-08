package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Carries the fields of a new control, the body of
 * POST /kazan/compliance/controls, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController#createControl}.
 *
 * Bigger picture:
 * A new control has no version yet, so unlike {@link ComplianceControlUpdateRequest}
 * this request carries none; the control starts at version 0. A missing outcome is
 * TODO, and a missing status is derived from the outcome.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param name control name, unique within the organization
 * @param description what the control covers; may be null
 * @param expected what a passing answer looks like
 * @param weight share of the control in the score, 1 to 100
 * @param category category of the control; null for an uncategorized control
 * @param outcome current outcome; null means TODO
 * @param status workflow status; null derives it from the outcome
 */
@Schema(description = "Control create request")
public record ComplianceControlCreateRequest(

        // Unique within the organization.
        @Schema(description = "Control name, unique in the organization", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Multi-factor sign-in for every account")
        @NotBlank(message = ComplianceControlConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = ComplianceControlConstant.NAME_MAX_LENGTH, message = ComplianceControlConstant.NAME_SIZE_MESSAGE)
        String name,

        // Optional detail on what the control covers.
        @Schema(description = "What the control covers", nullable = true,
                example = "Every user and admin account signs in with a second factor.")
        @Size(max = ComplianceControlConstant.TEXT_MAX_LENGTH, message = ComplianceControlConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // What a passing answer looks like.
        @Schema(description = "Expected state of a passing control", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "No account can sign in with a password alone.")
        @NotBlank(message = ComplianceControlConstant.EXPECTED_REQUIRED_MESSAGE)
        @Size(max = ComplianceControlConstant.TEXT_MAX_LENGTH, message = ComplianceControlConstant.EXPECTED_SIZE_MESSAGE)
        String expected,

        // Share of the control in the score; required, so a missing or null value is refused with 422.
        @Schema(description = "Weight in the score, 1 to 100", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "10")
        @Min(value = ComplianceControlConstant.MIN_WEIGHT, message = ComplianceControlConstant.WEIGHT_RANGE_MESSAGE)
        @Max(value = ComplianceControlConstant.MAX_WEIGHT, message = ComplianceControlConstant.WEIGHT_RANGE_MESSAGE)
        int weight,

        // Null for an uncategorized control, which counts only towards the overall score.
        @Schema(description = "Category; null for an uncategorized control", nullable = true,
                example = "IDENTITY")
        ComplianceControlCategory category,

        // Result of the last check; null starts the control as to do.
        @Schema(description = "Current outcome; null means TODO", nullable = true, example = "PASS")
        ComplianceControlOutcome outcome,

        // Workflow progress; null derives it from the outcome.
        @Schema(description = "Workflow status; null derives it from the outcome", nullable = true, example = "DONE")
        ComplianceControlStatus status
) {
}
