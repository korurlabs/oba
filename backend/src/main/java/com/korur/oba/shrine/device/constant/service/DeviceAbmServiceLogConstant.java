package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the Apple Business device writes and reads. They name ids, counts and codes, never a
 * serial number.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceAbmServiceLogConstant {

    private DeviceAbmServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ENTRY_APPLYING = "Applying an Apple Business list entry: organizationId={}";
    public static final String ENTRY_APPLIED = "Applied an Apple Business list entry: organizationId={}, stored={}";
    public static final String PROFILE_OUTCOME_RECORDING =
            "Recording an enrollment profile outcome: organizationId={}, errorCode={}";
    public static final String PROFILE_OUTCOME_RECORDED =
            "Recorded an enrollment profile outcome: organizationId={}, stored={}";
    public static final String AWAITING_PROFILE_LISTING = "Listing Macs awaiting the enrollment profile: organizationId={}";
    public static final String AWAITING_PROFILE_LISTED =
            "Listed Macs awaiting the enrollment profile: organizationId={}, count={}";
    public static final String NOT_LISTED_LISTING =
            "Listing Macs the device list has not named since: organizationId={}, listedSince={}";
    public static final String NOT_LISTED_LISTED =
            "Listed Macs the device list has not named: organizationId={}, count={}";
}
