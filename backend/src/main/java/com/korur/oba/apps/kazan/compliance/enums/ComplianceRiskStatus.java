package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records where a risk stands in the register, independent of its treatment option.
 *
 * Bigger picture:
 * Lets the register show which risks still need work. Kept apart from
 * {@link ComplianceRiskTreatment}, since the option says how a risk is treated and
 * the status how far that treatment has come.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceRiskStatus {

    // Identified and assessed; no treatment has started yet.
    OPEN,

    // The treatment plan is being carried out.
    IN_TREATMENT,

    // The treatment is done and the controls bring the risk to its residual level.
    CONTROLLED,

    // Management has accepted the remaining risk; an end state, unlike the treatment option ACCEPTANCE.
    ACCEPTED
}
