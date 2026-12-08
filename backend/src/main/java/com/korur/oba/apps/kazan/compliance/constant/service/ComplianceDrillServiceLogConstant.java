package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the drill command and query services.
 *
 * Bigger picture:
 * Every public service method logs what was asked at its start and the outcome at its end with these lines, so a
 * write or a surprising read can be traced to its request. Final with a private constructor, since it only holds
 * constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class ComplianceDrillServiceLogConstant {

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
    private ComplianceDrillServiceLogConstant() {
    }

    // Logged when an admin starts to create a drill.
    public static final String DRILL_CREATING = "Creating drill: userId={}, organizationId={}";

    // Logged after a drill is stored, with its key and number of objectives.
    public static final String DRILL_CREATED = "Drill created: id={}, organizationId={}, key={}, objectives={}";

    // Logged when an admin starts to edit a drill.
    public static final String DRILL_UPDATING = "Updating drill: id={}, userId={}, organizationId={}";

    // Logged after a drill is saved, with its number of objectives.
    public static final String DRILL_UPDATED = "Drill updated: id={}, organizationId={}, objectives={}";

    // Logged when an admin starts to delete a drill.
    public static final String DRILL_DELETING = "Deleting drill: id={}, userId={}, organizationId={}";

    // Logged after a drill is soft deleted.
    public static final String DRILL_DELETED = "Drill deleted: id={}, organizationId={}";

    // Logged when the drill list is asked for.
    public static final String DRILLS_LISTING = "Listing drills: organizationId={}";

    // Logged after the drill list is read, with the number of rows.
    public static final String DRILLS_LISTED = "Drills listed: organizationId={}, count={}";

    // Logged when one drill is asked for.
    public static final String DRILL_READING = "Reading drill: id={}, organizationId={}";

    // Logged after one drill is read.
    public static final String DRILL_READ = "Drill read: id={}, organizationId={}";

    // Logged when the detail of a drill is put together.
    public static final String DRILL_DETAIL_BUILDING = "Building drill detail: id={}, organizationId={}";

    // Logged after the detail of a drill is put together, with its number of objectives.
    public static final String DRILL_DETAIL_BUILT = "Drill detail built: id={}, organizationId={}, objectives={}";

    // Logged when another feature asks which drills exercise a playbook.
    public static final String DRILL_KEYS_BY_PLAYBOOK_READING = "Reading keys of drills using playbook: "
            + "playbookId={}, organizationId={}";

    // Logged after the keys of the drills that exercise a playbook are read.
    public static final String DRILL_KEYS_BY_PLAYBOOK_READ = "Keys of drills using playbook read: playbookId={}, "
            + "organizationId={}, count={}";

    // Logged when another feature asks which drills test a risk.
    public static final String DRILL_KEYS_BY_RISK_READING = "Reading keys of drills testing risk: riskId={}, "
            + "organizationId={}";

    // Logged after the keys of the drills that test a risk are read.
    public static final String DRILL_KEYS_BY_RISK_READ = "Keys of drills testing risk read: riskId={}, "
            + "organizationId={}, count={}";
}
