package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Approval state of a risk. An approved risk carries the date and its approvers,
 * a draft neither.
 */
public enum ComplianceRiskApproval {

    // Not approved yet; no approval date and no approvers.
    DRAFT,

    // Approved by management on approvedOn by the approvers in approvedBy.
    APPROVED
}
