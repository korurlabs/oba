package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records whether management has approved a risk. An approved risk carries the date
 * and its approvers, a draft neither, and a risk under review both or neither.
 *
 * Bigger picture:
 * Management approval of the risk assessment is what an auditor looks for, so the
 * risk service refuses an approval state that does not match its date and approvers.
 * A risk under review keeps its last approval visible until a review records a new one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
public enum ComplianceRiskApproval {

    // Not approved yet; no approval date and no approvers.
    DRAFT,

    // Being reassessed by its owners; keeps the last approval date and approvers, or has neither.
    IN_REVIEW,

    // Approved by management on approvedOn by the approvers in approvedBy.
    APPROVED
}
