package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;

/**
 * Purpose:
 * Holds how one Mac did on one device rule.
 *
 * Bigger picture:
 * One result per rule key, so a posture record shows every rule, including the ones that could not be judged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param ruleKey the rule
 * @param outcome how the Mac did on it
 */
public record ComplianceDeviceRuleResultInternal(

        // The rule the Mac was checked against.
        ComplianceDeviceRuleKey ruleKey,

        // How the Mac did on it.
        ComplianceDeviceRuleOutcome outcome
) {
}
