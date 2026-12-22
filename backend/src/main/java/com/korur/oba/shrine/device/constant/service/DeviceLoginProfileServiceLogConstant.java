package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the login profile services.
 *
 * Bigger picture:
 * A registration token lets one Mac join the organization's login, so no message carries it, and none carries a
 * serial number; a Mac is named by its device id.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileServiceLogConstant {

    private DeviceLoginProfileServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MISSING_LISTING = "Listing the Macs that need a login profile: limit={}";
    public static final String MISSING_LISTED = "Listed the Macs that need a login profile: count={}";
    public static final String APP_LISTS_LISTING = "Listing the Macs to ask for their apps: limit={}";
    public static final String APP_LISTS_LISTED = "Listed the Macs to ask for their apps: count={}";
    public static final String MAC_CLAIMING = "Claiming a Mac for its login profile: deviceId={}";
    public static final String MAC_CLAIMED = "Claimed a Mac for its login profile: deviceId={}, claimed={}";
    public static final String DELIVERING = "Delivering a login profile: deviceId={}";
    public static final String DELIVERED = "Delivered a login profile: deviceId={}, queued={}";
    public static final String PROFILE_RENEWING = "Asking for a new login profile: deviceId={}";
    public static final String PROFILE_RENEWED = "A new login profile will be sent: deviceId={}";
    public static final String PROFILE_QUEUEING = "Queueing a login profile: deviceId={}";
    public static final String PROFILE_QUEUED =
            "Queued a login profile: deviceId={}, commandId={}, issuer={}, tokenExpiresAt={}";
    public static final String WAITING_PROFILES_CANCELED =
            "Canceled the waiting login profiles of a Mac: deviceId={}, canceled={}";
    public static final String STEP_STARTING = "Starting a login profile step: step={}, deviceId={}";
    public static final String STEP_FINISHED = "Finished a login profile step: step={}, deviceId={}";
}
