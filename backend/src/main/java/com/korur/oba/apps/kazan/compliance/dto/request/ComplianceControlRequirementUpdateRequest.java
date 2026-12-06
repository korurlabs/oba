package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;

/**
 * Purpose:
 * Carries the full set of requirements of one framework that a control serves, the body of
 * PUT /kazan/compliance/controls/{controlId}/requirements, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController#setControlRequirements}.
 *
 * Bigger picture:
 * Replaces a control's links to the requirements of one framework at once. Links to
 * other frameworks stay; an empty list unlinks the framework; duplicate IDs collapse.
 * The version is the one the client read: a change of the links bumps the control's
 * version, so a replace against another version is refused with 409 and the stored
 * version, as
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}
 * checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param frameworkKey key of the framework whose links are replaced, case ignored
 * @param requirementIds IDs of the framework's requirements the control serves; may be empty
 * @param version the control version the replace is based on
 */
@Schema(description = "Control requirement update request")
public record ComplianceControlRequirementUpdateRequest(

        // Framework whose links the request replaces; links to other frameworks stay.
        @Schema(description = "Key of the framework whose links are replaced, case ignored",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "ISO27001:2022")
        @NotBlank(message = ComplianceFrameworkConstant.FRAMEWORK_KEY_REQUIRED_MESSAGE)
        @Size(max = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH,
                message = ComplianceFrameworkConstant.FRAMEWORK_KEY_SIZE_MESSAGE)
        String frameworkKey,

        // The full new set of the framework's links, not a delta; empty unlinks the framework.
        @Schema(description = "IDs of the framework's requirements the control serves; may be empty",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e\"]")
        @NotNull(message = ComplianceFrameworkConstant.REQUIREMENT_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceFrameworkConstant.REQUIREMENT_IDS_MAX_SIZE,
                message = ComplianceFrameworkConstant.REQUIREMENT_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceFrameworkConstant.REQUIREMENT_ID_REQUIRED_MESSAGE) UUID> requirementIds,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The control version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
