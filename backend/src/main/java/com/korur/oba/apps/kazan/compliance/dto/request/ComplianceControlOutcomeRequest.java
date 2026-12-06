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
 * Purpose:
 * Carries a control's current outcome and the version it was recorded against.
 *
 * Bigger picture:
 * The outcome feeds the score and the status follows from it. The version is the
 * one the client read; when the control changed since, the change is refused with
 * 409 and the stored version, as
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}
 * checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param outcome the current outcome
 * @param version the control version the change is based on
 */
@Schema(description = "Control outcome request")
public record ComplianceControlOutcomeRequest(

        // Result of the last check, which feeds the score.
        @Schema(description = "Current outcome", requiredMode = Schema.RequiredMode.REQUIRED, example = "PARTIAL")
        @NotNull(message = ComplianceControlConstant.OUTCOME_REQUIRED_MESSAGE)
        ComplianceControlOutcome outcome,

        // The version the client read; any other than the stored version is refused with 409.
        @Schema(description = "The control version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        @NotNull(message = ComplianceControlConstant.VERSION_REQUIRED_MESSAGE)
        Long version
) {
}
