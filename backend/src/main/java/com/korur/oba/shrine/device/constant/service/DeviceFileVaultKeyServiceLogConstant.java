package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the FileVault recovery key escrow. They name ids only, never the key or its CMS.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceFileVaultKeyServiceLogConstant {

    private DeviceFileVaultKeyServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RECOVERY_KEY_ESCROWING = "Escrowing FileVault recovery key: deviceId={}";
    public static final String RECOVERY_KEY_STORING =
            "Storing the reported FileVault recovery key if it is to be stored: deviceId={}, store={}";
    public static final String RECOVERY_KEY_UNCHANGED =
            "FileVault recovery key unchanged, nothing stored: deviceId={}, keyId={}";
    public static final String RECOVERY_KEY_NOT_OPENABLE =
            "FileVault recovery key does not open with the escrow pair, nothing stored: deviceId={}";
    public static final String RECOVERY_KEY_ESCROWED =
            "Escrowed FileVault recovery key: deviceId={}, keyId={}, supersededKeyId={}";
    public static final String SUPERSEDED_RECOVERY_KEY_IGNORED =
            "Superseded FileVault recovery key reported again, ignored: deviceId={}";
    public static final String CURRENT_KEY_STALE_CHECKING =
            "Checking whether the reported FileVault recovery key is to be stored: deviceId={}";
    public static final String CURRENT_KEY_STALE_CHECKED =
            "Checked whether the reported FileVault recovery key is to be stored: deviceId={}, store={}";
    public static final String SUPERSEDED_KEY_CHECKING =
            "Checking for a superseded FileVault recovery key: deviceId={}";
    public static final String SUPERSEDED_KEY_CHECKED =
            "Checked for a superseded FileVault recovery key: deviceId={}, superseded={}";
    public static final String RECOVERY_KEY_OPENING_CHECKING =
            "Checking whether a new FileVault recovery key opens with the escrow pair: deviceId={}";
    public static final String RECOVERY_KEY_OPENING_CHECKED =
            "Checked whether a new FileVault recovery key opens with the escrow pair: deviceId={}, opens={}";
}
