package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;

/**
 * Request payload for setting whether a requirement applies to the organization.
 *
 * applicable is boxed on purpose: a primitive would read a missing field as false
 * and silently exclude the requirement. The justification is stripped and a blank
 * one becomes null; it is required only when the requirement does not apply.
 */
@Schema(description = "Requirement applicability request")
public record ComplianceApplicabilityRequest(

        @Schema(description = "Whether the requirement applies to the organization",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
        @NotNull(message = ComplianceFrameworkConstant.APPLICABLE_REQUIRED_MESSAGE)
        Boolean applicable,

        @Schema(description = "Why the requirement applies or not; required when applicable is false",
                nullable = true, example = "No physical premises; all staff work remotely.")
        @Size(max = ComplianceFrameworkConstant.JUSTIFICATION_MAX_LENGTH,
                message = ComplianceFrameworkConstant.JUSTIFICATION_SIZE_MESSAGE)
        String justification
) {
}
