package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Treatment option of a risk, as the risk treatment method names them.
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
