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
 * Purpose:
 * Carries an organization's decision on whether a requirement applies to it.
 *
 * Bigger picture:
 * Feeds the Statement of Applicability. applicable is boxed on purpose: a primitive would read a missing field as false
 * and silently exclude the requirement. The justification is stripped and a blank
 * one becomes null; it is required only when the requirement does not apply.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param applicable whether the requirement applies to the organization
 * @param justification why the requirement applies or not; required when it does not
 */
@Schema(description = "Requirement applicability request")
public record ComplianceApplicabilityRequest(

        // Boxed so a missing value is refused instead of silently read as false.
        @Schema(description = "Whether the requirement applies to the organization",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
        @NotNull(message = ComplianceFrameworkConstant.APPLICABLE_REQUIRED_MESSAGE)
        Boolean applicable,

        // The reason for the decision; required when the requirement does not apply.
        @Schema(description = "Why the requirement applies or not; required when applicable is false",
                nullable = true, example = "No physical premises; all staff work remotely.")
        @Size(max = ComplianceFrameworkConstant.JUSTIFICATION_MAX_LENGTH,
                message = ComplianceFrameworkConstant.JUSTIFICATION_SIZE_MESSAGE)
        String justification
) {
}
