package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;

/**
 * Purpose:
 * Holds how one Mac did on one device rule.
 *
 * Bigger picture:
 * One result per rule key, so a posture record shows every rule, including the ones that could not be judged. Only
 * the vulnerability rule names what the Mac misses: the CVEs its finding lists. Every other rule leaves that empty.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 * @param ruleKey       the rule
 * @param outcome       how the Mac did on it
 * @param missingCveIds the fixed CVEs the Mac still carries, sorted; empty for every other rule
 */
public record ComplianceDeviceRuleResultInternal(

        // The rule the Mac was checked against.
        ComplianceDeviceRuleKey ruleKey,

        // How the Mac did on it.
        ComplianceDeviceRuleOutcome outcome,

        // The fixed CVEs the Mac still carries, sorted; empty for every rule but the vulnerability rule.
        List<String> missingCveIds
) {

    /**
     * Purpose:
     * Holds the result of a rule that names nothing the Mac misses.
     *
     * Bigger picture:
     * Every rule but the vulnerability rule judges a single reported value, so it has no CVEs to list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ruleKey the rule
     * @param outcome how the Mac did on it
     */
    public ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey ruleKey, ComplianceDeviceRuleOutcome outcome) {
        this(ruleKey, outcome, List.of());
    }
}
