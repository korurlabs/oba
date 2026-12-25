package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Log messages of the login profile endpoint.
 *
 * Bigger picture:
 * Kept apart from the service messages, so each layer logs and answers in its own words.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileControllerLogConstant {

    private DeviceLoginProfileControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROFILE_RENEW_REQUEST = "Received request to renew a login profile: deviceId={}";
    public static final String PROFILE_RENEW_COMPLETED = "Renew login profile request completed: deviceId={}";
}
