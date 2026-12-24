package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Holds the limits, validation messages and scores of Cloudflare's device posture check.
 *
 * Bigger picture:
 * Cloudflare reads a score from 0 to 100 per device and compares it with the threshold of its posture rule, so
 * Ulak answers only the two ends: passing or failing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class DevicePostureConstant {

    private DevicePostureConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Cloudflare sends at most 1,000 devices per request.
    public static final int MAX_DEVICES = 1000;
    // Cloudflare's device ids are UUIDs and Mac serials about a dozen characters; both bounds leave room.
    public static final int MAX_DEVICE_ID_LENGTH = 64;
    public static final int MAX_SERIAL_NUMBER_LENGTH = 64;
    public static final String DEVICES_REQUIRED_MESSAGE = "Devices are required";
    public static final String DEVICES_SIZE_MESSAGE = "At most 1000 devices per request";
    public static final String DEVICE_NULL_MESSAGE = "A device must not be null";
    public static final String DEVICE_ID_REQUIRED_MESSAGE = "Device id is required";
    public static final String DEVICE_ID_SIZE_MESSAGE = "Device id must be at most 64 characters";
    public static final String SERIAL_NUMBER_SIZE_MESSAGE = "Serial number must be at most 64 characters";

    // An enrolled Mac whose latest Kazan check passed every rule and that holds no open finding passes.
    public static final int SCORE_PASSING = 100;
    // Every other device fails: a FAIL or UNKNOWN in its latest check, never checked, open findings, not enrolled,
    // or unknown to the organization.
    public static final int SCORE_FAILING = 0;
    // The provider id Cloudflare gets for a device Ulak does not know.
    public static final String UNKNOWN_DEVICE_ID = "";
}
