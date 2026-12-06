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
 * Purpose:
 * Carries a control's new workflow status and the version it was set against.
 *
 * Bigger picture:
 * The status tracks the work on a control and never affects the score. The version
 * is the one the client read; when the control changed since, the change is refused
 * with 409 and the stored version, as
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}
 * checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param status the new workflow status
 * @param version the control version the change is based on
 */
@Schema(description = "Control status request")
public record ComplianceControlStatusRequest(

        // The new workflow progress of the control.
        @Schema(description = "Workflow status", requiredMode = Schema.RequiredMode.REQUIRED, example = "IN_PROGRESS")
        @NotNull(message = ComplianceControlConstant.STATUS_REQUIRED_MESSAGE)
        ComplianceControlStatus status,

        // The version the client read; any other than the stored version is refused with 409.
        @Schema(description = "The control version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        @NotNull(message = ComplianceControlConstant.VERSION_REQUIRED_MESSAGE)
        Long version
) {
}
