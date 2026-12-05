package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Request payload to create a control or to replace its fields.
 *
 * On create a missing outcome is TODO; on edit it keeps the current one. A
 * missing status is derived from the outcome on create and when the outcome
 * changes, and kept otherwise.
 */
@Schema(description = "Control create or update request")
public record ComplianceControlRequest(

        // Unique within the organization.
        @Schema(description = "Control name, unique in the organization", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Multi-factor sign-in for every account")
        @NotBlank(message = ComplianceControlConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = ComplianceControlConstant.NAME_MAX_LENGTH, message = ComplianceControlConstant.NAME_SIZE_MESSAGE)
        String name,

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

        // Share of the control in the score.
        @Schema(description = "Weight in the score, 1 to 100", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "10")
        @NotNull(message = ComplianceControlConstant.WEIGHT_REQUIRED_MESSAGE)
        @Min(value = ComplianceControlConstant.MIN_WEIGHT, message = ComplianceControlConstant.WEIGHT_RANGE_MESSAGE)
        @Max(value = ComplianceControlConstant.MAX_WEIGHT, message = ComplianceControlConstant.WEIGHT_RANGE_MESSAGE)
        Integer weight,

        // Position within the category; null means 0.
        @Schema(description = "Position within the category, 0 to 9999; null means 0", nullable = true,
                example = "1")
        @Min(value = ComplianceControlConstant.MIN_SORT_ORDER, message = ComplianceControlConstant.SORT_ORDER_RANGE_MESSAGE)
        @Max(value = ComplianceControlConstant.MAX_SORT_ORDER, message = ComplianceControlConstant.SORT_ORDER_RANGE_MESSAGE)
        Integer sortOrder,

        // Null for an uncategorized control, which counts only towards the overall score.
        @Schema(description = "Category; null for an uncategorized control", nullable = true,
                example = "IDENTITY")
        ComplianceControlCategory category,

        @Schema(description = "Current outcome; null means TODO on create and no change on edit", nullable = true,
                example = "PASS")
        ComplianceControlOutcome outcome,

        @Schema(description = "Workflow status; null derives it from the outcome on create or when the outcome "
                + "changes, and keeps it otherwise", nullable = true, example = "DONE")
        ComplianceControlStatus status
) {
}
