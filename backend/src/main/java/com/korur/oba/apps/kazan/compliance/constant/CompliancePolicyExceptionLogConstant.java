package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written before a policy lookup, a status change, a write based
 * on an older version, a review interval or a control link is refused.
 *
 * Bigger picture:
 * Each refusal is logged with the values it concerns, so a 404, 409 or 422 on the policy
 * register can be traced to the request. The policy text is never logged, since it can
 * hold internal details of the organization. Final with a private constructor, since it
 * only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePolicyExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private CompliancePolicyExceptionLogConstant() {
    }

    // Logged when the organization has no live policy with the requested ID.
    public static final String POLICY_NOT_FOUND = "Policy not found: policyId={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of policy {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when a retired policy is edited, reviewed or linked, which its read-only state forbids.
    public static final String POLICY_RETIRED = "Refused a change of retired policy {} in organization {}";

    // Logged when a policy that is not a draft is activated or deleted.
    public static final String POLICY_NOT_DRAFT = "Refused an action on policy {} in organization {} that needs "
            + "status DRAFT: status={}";

    // Logged when a policy that is not active is reviewed or retired.
    public static final String POLICY_NOT_ACTIVE = "Refused an action on policy {} in organization {} that needs "
            + "status ACTIVE: status={}";

    // Logged when a review interval falls outside the allowed months.
    public static final String REVIEW_INTERVAL_OUT_OF_RANGE = "Policy review interval out of range: months={}, "
            + "allowed {} to {}";

    // Logged when some linked control IDs are no control of the organization.
    public static final String POLICY_CONTROLS_NOT_FOUND = "Controls not found: controlIds={}, organizationId={}";
}
