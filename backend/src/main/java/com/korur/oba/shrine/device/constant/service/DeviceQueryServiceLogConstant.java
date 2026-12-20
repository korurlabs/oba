package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the reads of an organization's managed Macs. They name ids and counts, never a serial
 * number or an email.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceQueryServiceLogConstant {

    private DeviceQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DEVICES_LISTING = "Listing devices: organizationId={}, page={}, amount={}";
    public static final String DEVICES_LISTED = "Listed devices: organizationId={}, count={}, total={}";
    public static final String DEVICE_READING = "Reading device: deviceId={}";
    public static final String DEVICE_READ = "Read device: deviceId={}, enrolled={}";
}
