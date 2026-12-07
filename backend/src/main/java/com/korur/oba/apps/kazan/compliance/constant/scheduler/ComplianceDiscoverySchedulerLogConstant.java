package com.korur.oba.apps.kazan.compliance.constant.scheduler;

/**
 * Purpose:
 * Holds the log messages of the daily sync of discovered compliance assets.
 *
 * Bigger picture:
 * The daily run logs each failed sync with its stack trace and a summary at the end, so a
 * silent gap in the inventory can be traced. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceDiscoverySchedulerLogConstant {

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
     * @updated 2026-12-07
     */
    private ComplianceDiscoverySchedulerLogConstant() {
    }

    // Logged after the daily run, with the syncs it ran and how many failed.
    public static final String SYNC_RUN_COMPLETED = "Daily compliance discovery completed: runs={}, failed={}";

    // Logged when one sync of the daily run fails unexpectedly; the run goes on.
    public static final String SYNC_FAILED = "Daily compliance discovery failed: source={}, organizationId={}";
}
