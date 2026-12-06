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
 * Request payload to change the compliance settings of an organization.
 *
 * A new control key prefix applies to controls created afterwards; existing keys
 * keep their prefix and the numbering goes on.
 */
@Schema(description = "Compliance settings update request")
public record ComplianceSettingUpdateRequest(

        @Schema(description = "Key prefix of new controls, 2 to 10 upper-case letters and digits starting with a "
                + "letter", requiredMode = Schema.RequiredMode.REQUIRED, example = "KCTL")
        @NotBlank(message = ComplianceSettingConstant.CONTROL_KEY_PREFIX_REQUIRED_MESSAGE)
        @Pattern(regexp = ComplianceSettingConstant.CONTROL_KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.CONTROL_KEY_PREFIX_PATTERN_MESSAGE)
        String controlKeyPrefix
) {
}
