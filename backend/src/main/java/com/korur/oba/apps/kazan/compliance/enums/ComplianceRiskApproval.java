package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records whether management has approved a risk. An approved risk carries the date
 * and its approvers, a draft neither.
 *
 * Bigger picture:
 * Management approval of the risk assessment is what an auditor looks for, so the
 * risk service refuses an approval state that does not match its date and approvers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceRiskApproval {

    // Not approved yet; no approval date and no approvers.
    DRAFT,

    // Approved by management on approvedOn by the approvers in approvedBy.
    APPROVED
}
