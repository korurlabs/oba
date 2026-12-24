package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Holds the log messages of reading the open Kazan findings of the organization's Macs.
 *
 * Bigger picture:
 * A Mac is named by its device ID, never by its serial number.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class DeviceFindingQueryServiceLogConstant {

    private DeviceFindingQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DEVICE_FINDINGS_READING = "Reading the open findings of a device: deviceId={}";
    public static final String DEVICE_FINDINGS_READ = "Read the open findings of a device: deviceId={}, count={}";
    public static final String FINDINGS_LISTING = "Listing the open findings of devices: requested={}";
    public static final String FINDINGS_LISTED = "Listed the open findings of devices: requested={}, found={}";
    public static final String MAPPING_COMPLIANCE = "Mapping the compliance of a device: deviceId={}";
    public static final String COMPLIANCE_MAPPED = "Mapped the compliance of a device: deviceId={}, count={}";
    public static final String MAPPING_COMPLIANCE_LIST = "Mapping the compliance of devices: count={}";
    public static final String COMPLIANCE_LIST_MAPPED = "Mapped the compliance of devices: count={}";
    public static final String STEP_STARTING = "Starting a device finding step: step={}";
    public static final String STEP_FINISHED = "Finished a device finding step: step={}";
}
