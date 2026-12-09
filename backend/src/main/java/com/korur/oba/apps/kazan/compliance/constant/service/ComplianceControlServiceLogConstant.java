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
 * @updated 2026-12-07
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

    // Logged when an admin starts to create a control, before any check.
    public static final String CONTROL_CREATING = "Creating control: userId={}, organizationId={}, name={}";

    // Logged after a control is created, with the values that feed the score.
    public static final String CONTROL_CREATED = "Control created: id={}, organizationId={}, key={}, weight={}, "
            + "category={}, outcome={}, status={}";

    // Logged when an admin starts to edit a control, before any check.
    public static final String CONTROL_UPDATING = "Updating control: userId={}, id={}, organizationId={}, version={}";

    // Logged after a control is edited, with the score event the edit caused and the counts of its requirement and
    // asset replaces.
    public static final String CONTROL_UPDATED = "Control updated: id={}, organizationId={}, scoreEvent={}, "
            + "requirements={}, requirementsAdded={}, requirementsRemoved={}, assets={}, assetsAdded={}, "
            + "assetsRemoved={}";

    // Logged when an admin starts to record a control's outcome, before any check.
    public static final String CONTROL_OUTCOME_SETTING = "Setting control outcome: userId={}, id={}, organizationId={}, "
            + "outcome={}, version={}";

    // Logged after a control's outcome is set, with whether it changed.
    public static final String CONTROL_OUTCOME_SET = "Control outcome set: id={}, organizationId={}, outcome={}, "
            + "status={}, changed={}";

    // Logged when an admin starts to set a control's workflow status, before any check.
    public static final String CONTROL_STATUS_SETTING = "Setting control status: id={}, organizationId={}, status={}, "
            + "version={}";

    // Logged after a control's workflow status is set.
    public static final String CONTROL_STATUS_SET = "Control status set: id={}, organizationId={}, status={}";

    // Logged when an admin starts to delete a control, before any check.
    public static final String CONTROL_DELETING = "Deleting control: userId={}, id={}, organizationId={}";

    // Logged after a control is deleted.
    public static final String CONTROL_DELETED = "Control deleted: id={}, organizationId={}";

    // Logged when the control list is asked for.
    public static final String CONTROLS_LISTING = "Listing controls: organizationId={}";

    // Logged after the control list is read, with how many controls matched.
    public static final String CONTROLS_LISTED = "Controls listed: organizationId={}, count={}";

    // Logged when one control is asked for.
    public static final String CONTROL_READING = "Reading control: id={}, organizationId={}";

    // Logged after one control is read.
    public static final String CONTROL_READ = "Control read: id={}, organizationId={}";

    // Logged when the detail of a loaded control is built, for a read or after a write.
    public static final String CONTROL_DETAIL_BUILDING = "Building control detail: id={}, organizationId={}";

    // Logged after the detail of a control is built, with how many requirements and assets it is linked to.
    public static final String CONTROL_DETAIL_BUILT = "Control detail built: id={}, organizationId={}, requirements={}, "
            + "assets={}";

    // Logged when another domain asks for the controls among a set of IDs.
    public static final String CONTROLS_BY_IDS_READING = "Reading controls by IDs: organizationId={}, ids={}";

    // Logged after the controls among a set of IDs are read.
    public static final String CONTROLS_BY_IDS_READ = "Controls by IDs read: organizationId={}, found={}";

    // Logged when another domain, such as tickets, asks for the summaries of controls it links to.
    public static final String CONTROL_SUMMARIES_READING = "Reading control summaries by ID: organizationId={}, "
            + "requested={}";

    // Logged after the control summaries are read; fewer than requested means some controls are deleted or foreign.
    public static final String CONTROL_SUMMARIES_READ = "Control summaries read by ID: organizationId={}, found={}";
}
