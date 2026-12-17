package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records what the risk owners decided in one review of a risk.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks that the risk owners approve the treatment plan and accept the residual risk, and that risks
 * are reassessed at planned intervals. APPROVED is written only by the owner's approval of the risk; a review an
 * admin records is CHANGED or NO_CHANGE and leaves the risk's approval as it is. RESIDUAL_ACCEPTED is no longer
 * written and stays for the reviews recorded with it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
public enum ComplianceRiskReviewOutcome {

    // The owner approved the treatment plan and accepted the residual risk.
    APPROVED,

    // The owners accepted the residual level of the risk; kept for reviews recorded before the owner approved risks.
    RESIDUAL_ACCEPTED,

    // The risk was reassessed; the changed fields go through the risk update.
    CHANGED,

    // The risk was reviewed and nothing changed.
    NO_CHANGE
}
