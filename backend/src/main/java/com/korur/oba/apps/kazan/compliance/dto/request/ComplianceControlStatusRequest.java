package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Request payload to set a control's workflow status, which never affects the score.
 */
@Schema(description = "Control status request")
public record ComplianceControlStatusRequest(

        @Schema(description = "Workflow status", requiredMode = Schema.RequiredMode.REQUIRED, example = "IN_PROGRESS")
        @NotNull(message = ComplianceControlConstant.STATUS_REQUIRED_MESSAGE)
        ComplianceControlStatus status
) {
}
