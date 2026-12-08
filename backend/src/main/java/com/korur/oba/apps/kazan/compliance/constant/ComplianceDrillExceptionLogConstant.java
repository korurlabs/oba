package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written just before a drill request, or the delete of a risk a drill tests, is refused.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceDrillValidator} and
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator}, so every refusal leaves a line that
 * names the drill or risk and the organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class ComplianceDrillExceptionLogConstant {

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
    private ComplianceDrillExceptionLogConstant() {
    }

    // Logged when the organization has no live drill with the requested ID.
    public static final String DRILL_NOT_FOUND = "Drill not found: drillId={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of drill {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when a drill names a risk that is no live risk of its organization.
    public static final String DRILL_RISK_NOT_FOUND = "Drill risk not usable: riskId={}, organizationId={}";

    // Logged when a drill names a playbook that is no live playbook of its organization.
    public static final String DRILL_PLAYBOOK_NOT_FOUND = "Drill playbook not usable: playbookId={}, "
            + "organizationId={}";

    // Logged when objectives name controls that are no controls of the organization.
    public static final String DRILL_CONTROLS_NOT_FOUND = "Drill objective controls not found: controlIds={}, "
            + "organizationId={}";

    // Logged when the assignee is no agent of the organization that its routine can fire now.
    public static final String DRILL_ASSIGNEE_NOT_FIREABLE = "Drill assignee cannot be fired: assigneeId={}, "
            + "organizationId={}";

    // Logged when the reviewer is no person who is an active member of the organization.
    public static final String DRILL_REVIEWER_NOT_ACTIVE_PERSON = "Drill reviewer is no active person member: "
            + "reviewerId={}, organizationId={}";

    // Logged when a risk delete is refused because drills still test the risk.
    public static final String RISK_HAS_DRILLS = "Risk tested by drills: riskId={}, organizationId={}, drillKeys={}";
}
