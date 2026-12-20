package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the device baseline reads.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceBaselineQueryServiceLogConstant {

    private DeviceBaselineQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String EFFECTIVE_BASELINE_READING = "Reading the effective device baseline";
    public static final String EFFECTIVE_BASELINE_READ = "Read the effective device baseline: defaults={}";
    public static final String MAPPING_BASELINE = "Mapping the device baseline: defaults={}";
    public static final String BASELINE_MAPPED = "Mapped the device baseline";
}
