package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written before a risk lookup, its approval, its acceptance or its links is refused,
 * and when a risk value cannot be handled.
 *
 * Bigger picture:
 * Each refusal is logged with the values it concerns, so a 404 or 422 on the risk register can be traced to the
 * request. A risk score outside 1 to 25 cannot come from the two 1 to 5 scales, so it means a programming error;
 * the message says so, so the cause is clear from the log alone. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceRiskExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceRiskExceptionLogConstant() {
    }

    // Logged when the organization has no risk with the requested ID.
    public static final String RISK_NOT_FOUND = "Risk not found: riskId={}, organizationId={}";

    // Logged when the approval date and approvers do not match the approval state.
    public static final String RISK_APPROVAL_INCONSISTENT = "Risk approval inconsistent: approval={}, approvedOn={}, "
            + "approversGiven={}";

    // Logged when a risk is accepted without a justification.
    public static final String RISK_ACCEPTANCE_JUSTIFICATION_MISSING =
            "Risk acceptance without justification: treatment={}";

    // Logged when some linked vulnerability IDs are no live vulnerability of the organization.
    public static final String RISK_VULNERABILITIES_NOT_FOUND = "Vulnerabilities not found: vulnerabilityIds={}, "
            + "organizationId={}";

    // Logged when some linked control IDs are no control of the organization.
    public static final String RISK_CONTROLS_NOT_FOUND = "Controls not found: controlIds={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of risk {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when a review is dated after today.
    public static final String REVIEW_DATE_IN_FUTURE = "Risk review dated in the future: riskId={}, reviewedOn={}, "
            + "today={}";

    // Logged when the next review is not after the review or lies more than the allowed months after it.
    public static final String NEXT_REVIEW_OUT_OF_RANGE = "Risk review with next review out of range: riskId={}, "
            + "reviewedOn={}, nextReviewOn={}";

    // Logged when some reviewers are no active member of the organization.
    public static final String REVIEWERS_NOT_MEMBERS = "Risk reviewers not members: reviewerIds={}, organizationId={}";

    // Logged when the owner a write names is no active member of the organization.
    public static final String OWNER_NOT_MEMBER = "Risk owner not a member: ownerId={}, organizationId={}";

    // Logged when a review that approves or accepts the risk leaves its owner out.
    public static final String REVIEW_OWNER_MISSING =
            "Risk review leaves out the owner: riskId={}, ownerId={}, outcome={}, reviewerIds={}";

    // Logged when the owner a write names holds the internal auditor position.
    public static final String OWNER_INTERNAL_AUDITOR =
            "Risk owner is an internal auditor: ownerId={}, organizationId={}";

    // Logged when a review that approves or accepts the risk names internal auditors among its reviewers.
    public static final String REVIEW_INTERNAL_AUDITORS =
            "Risk review names internal auditors: riskId={}, outcome={}, reviewerIds={}";

    // Logged when a risk score falls in no level, which likelihood times impact on 1 to 5 scales cannot produce.
    public static final String COMPLIANCE_RISK_SCORE_OUT_OF_RANGE = "Risk score {} is outside 1 to 25: "
            + "likelihood times impact on two 1 to 5 scales cannot produce it";
}
