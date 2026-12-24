package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Holds the log messages of Cloudflare's device posture check: scoring the devices and mapping the scores to
 * Cloudflare's answer.
 *
 * Bigger picture:
 * Counts only: a device is never named by its serial number or its user's email.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class DevicePostureQueryServiceLogConstant {

    private DevicePostureQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DEVICES_SCORING = "Scoring devices for Cloudflare: requested={}";
    public static final String DEVICES_SCORED = "Scored devices for Cloudflare: requested={}, matched={}";
    public static final String POSTURE_SCORES_MAPPING = "Mapping posture scores for Cloudflare: devices={}";
    public static final String POSTURE_SCORES_MAPPED = "Mapped posture scores for Cloudflare: devices={}";
    public static final String STEP_STARTING = "Starting a device posture step: step={}";
    public static final String STEP_FINISHED = "Finished a device posture step: step={}";
}
