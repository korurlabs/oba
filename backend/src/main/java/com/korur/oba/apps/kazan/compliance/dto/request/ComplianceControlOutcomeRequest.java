package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * Request payload to record a control's current outcome. The status follows from
 * the outcome.
 */
@Schema(description = "Control outcome request")
public record ComplianceControlOutcomeRequest(

        @Schema(description = "Current outcome", requiredMode = Schema.RequiredMode.REQUIRED, example = "PARTIAL")
        @NotNull(message = ComplianceControlConstant.OUTCOME_REQUIRED_MESSAGE)
        ComplianceControlOutcome outcome
) {
}
