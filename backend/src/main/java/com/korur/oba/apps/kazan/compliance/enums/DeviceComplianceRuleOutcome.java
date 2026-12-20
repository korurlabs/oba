package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Tells how a Mac did on one device rule.
 *
 * Bigger picture:
 * UNKNOWN keeps a missing answer apart from a failure: a Mac that has not reported a value, or a rule the baseline
 * gives nothing to check, neither passes nor opens a finding. Only FAIL opens one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum DeviceComplianceRuleOutcome {

    // The Mac meets the rule.
    PASS,

    // The Mac breaks the rule.
    FAIL,

    // The rule could not be judged: the Mac did not report the value, or there is nothing to compare it with.
    UNKNOWN
}
