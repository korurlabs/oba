package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of revealing a Mac's secret. They name ids and counts only, never the secret or the
 * reason.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceSecretRevealServiceLogConstant {

    private DeviceSecretRevealServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FILEVAULT_KEY_REVEALING = "Revealing FileVault recovery key: deviceId={}";
    public static final String FILEVAULT_KEY_REVEALED =
            "Revealed FileVault recovery key: deviceId={}, keyId={}, revealId={}, ownersNotified={}";
}
