package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of reading where the organization's profiles stand on a Mac. They give ids and counts only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceProfileStatusQueryServiceLogConstant {

    private DeviceProfileStatusQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROFILE_STATUSES_LISTING = "Listing device profile statuses: deviceId={}";
    public static final String PROFILE_STATUSES_LISTED = "Listed device profile statuses: deviceId={}, count={}";
    public static final String MAPPING_PROFILE_STATUSES = "Mapping device profile statuses: count={}";
    public static final String PROFILE_STATUSES_MAPPED = "Mapped device profile statuses: count={}";
    public static final String STEP_STARTING = "Starting a device profile status step: step={}";
    public static final String STEP_FINISHED = "Finished a device profile status step: step={}";
}
