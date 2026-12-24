package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the delivery of a changed device baseline to the Macs. They name ids and counts only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class DeviceBaselineDeliveryServiceLogConstant {

    private DeviceBaselineDeliveryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String BASELINE_DELIVERING = "Delivering the device baseline to the Macs";
    public static final String BASELINE_DELIVERED = "Delivered the device baseline: enrollments={}, commands={}";
    public static final String NO_ACTIVE_ENROLLMENT = "No Mac has an active enrollment; nothing is regenerated";
    public static final String ENROLLMENT_ENDED = "The Mac's enrollment ended before its baseline was queued: "
            + "deviceId={}";
    public static final String DEVICE_RETIRED = "The Mac was retired before its baseline was queued: deviceId={}";
    public static final String WAITING_COMMANDS_CANCELED = "Cancelled superseded baseline commands: "
            + "enrollmentId={}, requestType={}, canceled={}";
    public static final String NEW_MAC_DELIVERING = "Delivering every baseline profile to a newly enrolled Mac: "
            + "enrollmentId={}";
    public static final String NEW_MAC_DELIVERED = "Delivered the baseline to a newly enrolled Mac: enrollmentId={}, "
            + "commands={}";
    public static final String NEW_MAC_DECLARATIONS_SAVED = "Stored the update declarations for a newly enrolled "
            + "Mac: changed={}";
    public static final String MISSING_PROFILES_DELIVERING = "Delivering the baseline profiles a Mac lacks: "
            + "enrollmentId={}, reportedProfiles={}";
    public static final String MISSING_PROFILES_DELIVERED = "Delivered the baseline profiles a Mac lacked: "
            + "enrollmentId={}, installs={}";
    public static final String COMMAND_STILL_OPEN = "A baseline command is still open for the Mac: enrollmentId={}, "
            + "requestType={}, profileIdentifier={}";
    public static final String BASELINE_LOCKING = "Taking the baseline lock before an enrollment is promoted";
    public static final String BASELINE_LOCKED = "Took the baseline lock before an enrollment is promoted";
    public static final String MISSING_PROFILES_CHECKING = "Checking whether a baseline profile was never stored";
    public static final String MISSING_PROFILES_CHECKED = "Checked the stored baseline profiles: "
            + "profileMissing={}";
    public static final String STEP_STARTING = "Starting a device baseline delivery step: step={}";
    public static final String STEP_FINISHED = "Finished a device baseline delivery step: step={}";
}
