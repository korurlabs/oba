package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Status of one requirement for one organization, derived on every read from its
 * applicability and the outcomes of its linked controls, and never stored. See
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceReadinessCalculator}
 * for the rules.
 */
public enum ComplianceRequirementStatus {

    // Every linked control that counts passed.
    MET,

    // At least one linked control passed in full or in part, and none failed.
    PARTIAL,

    // At least one linked control failed or lacks a license.
    NOT_MET,

    // Every linked control that counts is still to do.
    UNKNOWN,

    // No linked control counts: none is linked, or only controls that do not apply.
    GAP,

    // The organization set the requirement as not applicable.
    NOT_APPLICABLE
}
