package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the device posture check.
 *
 * Bigger picture:
 * A Mac is named by its device ID, never by its serial number. Besides ids and counts, only the macOS version a
 * Mac reported is logged, and only when no security release of its major version is known.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
public final class ComplianceDevicePostureServiceLogConstant {

    private ComplianceDevicePostureServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Logged when the enrolled Macs of an organization start to be checked.
    public static final String POSTURE_CHECKING = "Checking device posture: organizationId={}";

    // Logged when a Mac's major version was read but no security release of it is known, so its update rule is
    // UNKNOWN.
    public static final String SECURITY_RELEASE_UNKNOWN =
            "No macOS security release known for a Mac: organizationId={}, deviceId={}, osVersion={}";

    // Logged for each Mac checked, with how many rules failed and how many could not be judged.
    public static final String DEVICE_CHECKED =
            "Device checked: organizationId={}, deviceId={}, failed={}, unknown={}";

    // Logged after every enrolled Mac of an organization is checked.
    public static final String POSTURE_CHECKED = "Device posture checked: organizationId={}, devices={}";

    // Logged when the checks of an organization's Macs start to be recorded as evidence.
    public static final String EVIDENCE_RECORDING = "Recording device posture evidence: organizationId={}, devices={}";

    // Logged once the snapshots and their evidence are stored, with how many DEVICES controls they prove.
    public static final String EVIDENCE_RECORDED =
            "Device posture evidence recorded: organizationId={}, devices={}, controls={}";

    // Logged when the snapshot and the evidence of one Mac's check start to be put together.
    public static final String SNAPSHOT_BUILDING = "Building a device posture snapshot: deviceId={}";

    // Logged when the snapshot of one Mac's check is put together.
    public static final String SNAPSHOT_BUILT = "Built a device posture snapshot: deviceId={}";

    // Logged when the evidence of one stored snapshot starts to be put together.
    public static final String EVIDENCE_BUILDING = "Building device posture evidence: snapshotId={}";

    // Logged when the evidence of one stored snapshot is put together.
    public static final String EVIDENCE_BUILT = "Built device posture evidence: snapshotId={}";

    // Logged when a step of the posture check starts.
    public static final String STEP_STARTING = "Starting a device posture step: step={}";

    // Logged when a step of the posture check finishes.
    public static final String STEP_FINISHED = "Finished a device posture step: step={}";
}
