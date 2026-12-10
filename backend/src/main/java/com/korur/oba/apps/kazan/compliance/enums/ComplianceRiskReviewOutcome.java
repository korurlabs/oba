package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records what the risk owners decided in one review of a risk.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks that the risk owners approve the treatment plan and accept the residual risk, and that risks
 * are reassessed at planned intervals. APPROVED and RESIDUAL_ACCEPTED are owner approvals, so a review with one of
 * them approves the risk on the review date; CHANGED and NO_CHANGE leave the risk's approval as it is.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
public enum ComplianceRiskReviewOutcome {

    // The owners approved the treatment plan.
    APPROVED,

    // The owners accepted the residual level of the risk.
    RESIDUAL_ACCEPTED,

    // The risk was reassessed; the changed fields go through the risk update.
    CHANGED,

    // The risk was reviewed and nothing changed.
    NO_CHANGE
}
