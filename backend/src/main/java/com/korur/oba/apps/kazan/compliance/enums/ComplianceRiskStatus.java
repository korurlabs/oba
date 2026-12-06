package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Status of a risk in the register, independent of its treatment option.
 */
public enum ComplianceRiskStatus {

    // Identified and assessed; no treatment has started yet.
    OPEN,

    // The treatment plan is being carried out.
    IN_TREATMENT,

    // The treatment is done and the controls bring the risk to its residual level.
    CONTROLLED,

    // Management has accepted the remaining risk; the end state of any treatment, not
    // the same as the treatment option ACCEPTANCE.
    ACCEPTED
}
