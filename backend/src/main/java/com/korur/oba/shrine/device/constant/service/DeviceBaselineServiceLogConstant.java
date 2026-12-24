package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the device baseline changes. They name ids, flags and counts only, never an email address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceBaselineServiceLogConstant {

    private DeviceBaselineServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String BASELINE_UPDATING = "Updating the device baseline";
    public static final String BASELINE_UPDATED = "Updated the device baseline: changed={}, commands={}, "
            + "ownerEmails={}";
    public static final String BASELINE_CHANGED = "Changed the device baseline: baselineId={}";
    public static final String BASELINE_UNCHANGED = "The device baseline request equals the effective baseline; "
            + "nothing is written";
    public static final String OWNER_EMAILS_QUEUED = "Queued the baseline change emails: owners={}";
    public static final String STEP_STARTING = "Starting a device baseline step: step={}";
    public static final String STEP_FINISHED = "Finished a device baseline step: step={}";
}
