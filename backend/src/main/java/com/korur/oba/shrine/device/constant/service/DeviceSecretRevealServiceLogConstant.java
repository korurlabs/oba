package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of revealing a Mac's secret. They name ids and counts only, never the secret or the
 * reason.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceSecretRevealServiceLogConstant {

    private DeviceSecretRevealServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FILEVAULT_KEY_REVEALING = "Revealing FileVault recovery key: deviceId={}";
    public static final String FILEVAULT_KEY_REVEALED =
            "Revealed FileVault recovery key: deviceId={}, keyId={}, revealId={}, ownersNotified={}, "
                    + "rotationRequested={}";
    public static final String ROTATION_WAITING_CHECKING = "Checking for a waiting FileVault key rotation: deviceId={}";
    public static final String ROTATION_WAITING_CHECKED =
            "Checked for a waiting FileVault key rotation: deviceId={}, waiting={}";
    public static final String ROTATION_QUEUEING = "Queueing a FileVault key rotation: deviceId={}, managed={}, "
            + "waiting={}";
    public static final String ROTATION_QUEUED = "Queued a FileVault key rotation: deviceId={}, commandUuid={}";
    public static final String ROTATION_STEP_FINISHED = "FileVault key rotation step finished: deviceId={}, "
            + "queued={}";
}
