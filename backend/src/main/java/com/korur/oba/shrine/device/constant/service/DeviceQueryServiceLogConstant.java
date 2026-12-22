package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the reads of an organization's managed Macs. They name ids and counts, never a serial
 * number or an email.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceQueryServiceLogConstant {

    private DeviceQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DEVICES_LISTING = "Listing devices: organizationId={}, page={}, amount={}";
    public static final String DEVICES_LISTED = "Listed devices: organizationId={}, count={}, total={}";
    public static final String DEVICE_READING = "Reading device: deviceId={}";
    public static final String DEVICE_READ = "Read device: deviceId={}, enrolled={}";
    public static final String ENROLLED_DEVICES_LISTING = "Listing enrolled devices: organizationId={}";
    public static final String ENROLLED_DEVICES_LISTED = "Listed enrolled devices: organizationId={}, count={}";
    public static final String POSTURE_DEVICES_LISTING = "Listing device posture: organizationId={}";
    public static final String POSTURE_DEVICES_LISTED = "Listed device posture: organizationId={}, count={}, withSecurityInfo={}";
    public static final String PAGE_SECURITY_INFO_READING = "Reading the security state of a page of devices: "
            + "organizationId={}, count={}";
    public static final String PAGE_SECURITY_INFO_READ = "Read the security state of a page of devices: "
            + "organizationId={}, withSecurityInfo={}";
    public static final String DEVICE_HISTORY_CHECKING = "Checking whether organization {} ever managed a device";
    public static final String DEVICE_HISTORY_CHECKED = "Checked device history: organizationId={}, any={}";
    public static final String DEVICE_ORGANIZATIONS_LISTING = "Listing organizations that ever managed a device";
    public static final String DEVICE_ORGANIZATIONS_LISTED = "Listed organizations that ever managed a device: count={}";
}
