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
 * A new control key prefix applies to controls created afterwards; existing keys keep their prefix and the numbering
 * goes on. The same holds for the risk, asset, evidence and policy key prefixes, which are optional: a missing one
 * keeps the saved prefix, so a client that knows only the control key prefix changes nothing else.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 * @param controlKeyPrefix the key prefix of new controls, required
 * @param riskKeyPrefix the key prefix of new risks, or null to keep the saved one
 * @param assetKeyPrefix the key prefix of new assets, or null to keep the saved one
 * @param evidenceKeyPrefix the key prefix of new evidence, or null to keep the saved one
 * @param policyKeyPrefix the key prefix of new policies, or null to keep the saved one
 */
@Schema(description = "Compliance settings update request")
public record ComplianceSettingUpdateRequest(

        // Prefix of the keys of controls created from now on, such as KCTL.
        @Schema(description = "Key prefix of new controls, 2 to 10 upper-case letters and digits starting with a "
                + "letter", requiredMode = Schema.RequiredMode.REQUIRED, example = "KCTL")
        @NotBlank(message = ComplianceSettingConstant.CONTROL_KEY_PREFIX_REQUIRED_MESSAGE)
        @Pattern(regexp = ComplianceSettingConstant.KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.CONTROL_KEY_PREFIX_PATTERN_MESSAGE)
        String controlKeyPrefix,

        // Prefix of the keys of risks created from now on, such as KRSK; null keeps the saved one.
        @Schema(description = "Key prefix of new risks, 2 to 10 upper-case letters and digits starting with a "
                + "letter; null keeps the saved prefix", nullable = true, example = "KRSK")
        @Pattern(regexp = ComplianceSettingConstant.KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.RISK_KEY_PREFIX_PATTERN_MESSAGE)
        String riskKeyPrefix,

        // Prefix of the keys of assets created from now on, such as KAST; null keeps the saved one.
        @Schema(description = "Key prefix of new assets, 2 to 10 upper-case letters and digits starting with a "
                + "letter; null keeps the saved prefix", nullable = true, example = "KAST")
        @Pattern(regexp = ComplianceSettingConstant.KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.ASSET_KEY_PREFIX_PATTERN_MESSAGE)
        String assetKeyPrefix,

        // Prefix of the keys of evidence created from now on, such as KEVD; null keeps the saved one.
        @Schema(description = "Key prefix of new evidence, 2 to 10 upper-case letters and digits starting with a "
                + "letter; null keeps the saved prefix", nullable = true, example = "KEVD")
        @Pattern(regexp = ComplianceSettingConstant.KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.EVIDENCE_KEY_PREFIX_PATTERN_MESSAGE)
        String evidenceKeyPrefix,

        // Prefix of the keys of policies created from now on, such as KPOL; null keeps the saved one.
        @Schema(description = "Key prefix of new policies, 2 to 10 upper-case letters and digits starting with a "
                + "letter; null keeps the saved prefix", nullable = true, example = "KPOL")
        @Pattern(regexp = ComplianceSettingConstant.KEY_PREFIX_PATTERN,
                message = ComplianceSettingConstant.POLICY_KEY_PREFIX_PATTERN_MESSAGE)
        String policyKeyPrefix
) {
}
