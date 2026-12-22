package com.korur.oba.apps.kazan.compliance.dto.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;

/**
 * Purpose:
 * One rule of a device posture snapshot: the rule, how the Mac did on it and the value it was judged on.
 *
 * Bigger picture:
 * Stored in the snapshot's results column, so the evidence shows next to every outcome what the Mac reported at that
 * check, even after the Mac reports something else.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "One rule of a device posture snapshot")
public record ComplianceDevicePostureRuleEntry(

        @Schema(description = "The rule the Mac was checked against", example = "FILEVAULT")
        ComplianceDeviceRuleKey ruleKey,

        @Schema(description = "How the Mac did on the rule", example = "PASS")
        ComplianceDeviceRuleOutcome outcome,

        @Schema(description = "The value the Mac reported for the rule; null when it reported none", nullable = true,
                example = "true")
        String observed
) {
}
