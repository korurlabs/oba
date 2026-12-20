package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Log messages of the secret reveal endpoints. They never name the secret or the reason.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceSecretRevealControllerLogConstant {

    private DeviceSecretRevealControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FILEVAULT_KEY_REVEAL_REQUEST = "Request to reveal FileVault recovery key: deviceId={}";
    public static final String FILEVAULT_KEY_REVEAL_COMPLETED = "Revealed FileVault recovery key: deviceId={}";
}
