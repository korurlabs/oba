package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records whether the risk owner has approved a risk. An approved risk carries the day
 * and its approver, a draft neither, and a risk under review its last approval or none.
 *
 * Bigger picture:
 * ISO/IEC 27001 6.1.3 f) asks the risk owner to approve the treatment plan and accept the
 * residual risk, so only the owner's approval sets APPROVED. A change of the assessment of
 * an approved risk sends it back to IN_REVIEW, which keeps the last approval visible until
 * the owner approves again. A risk approved before owners approved risks is IN_REVIEW with
 * its approval day and no approver.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-17
 */
public enum ComplianceRiskApproval {

    // Not approved yet; no approval day and no approver.
    DRAFT,

    // Waiting for the owner's approval after a change; keeps the last approval day and approver, or has neither.
    IN_REVIEW,

    // Approved by its owner on approvedOn; approvedById names the owner who approved.
    APPROVED
}
