package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the treatment option of a risk, as the risk treatment method names them.
 *
 * Bigger picture:
 * Recorded on every risk so the register follows the documented treatment method.
 * ACCEPTANCE needs a justification, which the risk service checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceRiskTreatment {

    // Lower likelihood or impact with controls; the norm.
    REDUCTION,

    // Stop the activity that causes the risk.
    AVOIDANCE,

    // Share the risk with a third party, such as an insurer or a supplier.
    TRANSFER,

    // Accept the risk as it is; only top management decides, with a justification.
    ACCEPTANCE
}
