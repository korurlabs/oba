package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;

/**
 * Purpose:
 * Carries the new compliance settings of an organization, the body of
 * PUT /kazan/compliance/settings, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceSettingController#updateComplianceSetting}.
 *
 * Bigger picture:
 * A new control key prefix applies to controls created afterwards; existing keys
 * keep their prefix and the numbering goes on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param controlKeyPrefix the key prefix of new controls
 */
@Schema(description = "Compliance settings update request")
public record ComplianceSettingUpdateRequest(

        // Prefix of the keys of controls created from now on, such as KCTL.
        @Schema(description = "Key prefix of new controls, 2 to 10 upper-case letters and digits starting with a "
                + "letter", requiredMode = Schema.RequiredMode.REQUIRED, example = "KCTL")
        @NotBlank(message = ComplianceSettingConstant.CONTROL_KEY_PREFIX_REQUIRED_MESSAGE)
        @Pattern(regexp = ComplianceSettingConstant.CONTROL_KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.CONTROL_KEY_PREFIX_PATTERN_MESSAGE)
        String controlKeyPrefix
) {
}
