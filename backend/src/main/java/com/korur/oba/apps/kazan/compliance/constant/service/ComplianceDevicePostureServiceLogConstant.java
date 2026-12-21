package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the device posture check.
 *
 * Bigger picture:
 * The messages carry ids, serial numbers and counts only; no reported value of a Mac is logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class ComplianceDevicePostureServiceLogConstant {

    private ComplianceDevicePostureServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Logged when the enrolled Macs of an organization start to be checked.
    public static final String POSTURE_CHECKING = "Checking device posture: organizationId={}";

    // Logged when no security release of a Mac's major version is known, so its update rule is UNKNOWN.
    public static final String SECURITY_RELEASE_UNKNOWN =
            "No macOS security release known for a Mac: organizationId={}, serialNumber={}, osVersion={}";

    // Logged for each Mac checked, with how many rules failed and how many could not be judged.
    public static final String DEVICE_CHECKED =
            "Device checked: organizationId={}, serialNumber={}, failed={}, unknown={}";

    // Logged after every enrolled Mac of an organization is checked.
    public static final String POSTURE_CHECKED = "Device posture checked: organizationId={}, devices={}";
}
