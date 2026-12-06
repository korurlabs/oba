package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl}
 * writes after a control is created, changed or deleted.
 *
 * Bigger picture:
 * Each line names the control and the organization, and the values that move the
 * score, so a score change can be traced back to the control write that caused it.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceControlServiceLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     */
    private ComplianceControlServiceLogConstant() {
    }

    // Logged after a control is created, with the values that feed the score.
    public static final String CONTROL_CREATED = "Control created: id={}, organizationId={}, key={}, weight={}, "
            + "category={}, outcome={}, status={}";

    // Logged after a control is edited, with the score event the edit caused and the counts of its requirement and
    // asset replaces.
    public static final String CONTROL_UPDATED = "Control updated: id={}, organizationId={}, scoreEvent={}, "
            + "requirements={}, requirementsAdded={}, requirementsRemoved={}, assets={}, assetsAdded={}, "
            + "assetsRemoved={}";

    // Logged after a control's outcome is set, with whether it changed.
    public static final String CONTROL_OUTCOME_SET = "Control outcome set: id={}, organizationId={}, outcome={}, "
            + "status={}, changed={}";

    // Logged after a control's workflow status is set.
    public static final String CONTROL_STATUS_SET = "Control status set: id={}, organizationId={}, status={}";

    // Logged after a control is deleted.
    public static final String CONTROL_DELETED = "Control deleted: id={}, organizationId={}";
}
