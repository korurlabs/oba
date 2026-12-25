package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Response messages of the login profile endpoint.
 *
 * Bigger picture:
 * Kept apart from the service messages, so each layer logs and answers in its own words.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileControllerResponseConstant {

    private DeviceLoginProfileControllerResponseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RESPONSE_PROFILE_RENEWED = "A new login profile will be sent to the device";
}
