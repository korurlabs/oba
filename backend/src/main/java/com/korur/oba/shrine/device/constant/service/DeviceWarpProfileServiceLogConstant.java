package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the delivery of the WARP profile to a Mac. They name ids, versions and counts only, never the
 * Cloudflare team.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class DeviceWarpProfileServiceLogConstant {

    private DeviceWarpProfileServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String WARP_PROFILE_DELIVERING = "Delivering the WARP profile to a Mac: enrollmentId={}, "
            + "reportedProfiles={}";
    public static final String WARP_PROFILE_DELIVERED = "Delivered the WARP profile to a Mac: enrollmentId={}, "
            + "commands={}";
    public static final String WARP_WAITING_COMMANDS_CANCELED = "Canceled the waiting WARP profile commands of a "
            + "Mac: enrollmentId={}, requestType={}, canceled={}";
    public static final String WARP_INSTALL_RESTORED = "Set the WARP install record back to installed after its "
            + "removal was canceled: enrollmentId={}, installedVersion={}";
    public static final String WARP_INSTALL_CLOSED = "Set the WARP install record to removed after its install was "
            + "canceled on a Mac without the profile: enrollmentId={}";
    public static final String WARP_COMMAND_STILL_OPEN = "A WARP profile command is still open for the Mac: "
            + "enrollmentId={}, requestType={}";
    public static final String STEP_STARTING = "Starting a WARP profile step: step={}";
    public static final String STEP_FINISHED = "Finished a WARP profile step: step={}";
}
