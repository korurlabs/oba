package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the implementation status of one requirement for one organization, as a
 * Statement of Applicability states it.
 *
 * Bigger picture:
 * Derived on every read from the requirement's applicability and the outcomes of its
 * linked controls, and never stored, so it cannot drift from the controls it is based
 * on. {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator}
 * holds the rules.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceRequirementStatus {

    // Every linked control that counts passed.
    IMPLEMENTED,

    // At least one linked control passed in full or in part, and none failed.
    PARTIALLY_IMPLEMENTED,

    // A linked control failed or lacks a license, no linked control counts, or every
    // one that counts is still to do.
    NOT_IMPLEMENTED,

    // The organization set the requirement as not applicable.
    NOT_APPLICABLE
}
