package com.korur.oba.shrine.device.constant.validator;

/**
 * Purpose:
 * Log messages of the refused secret reveals.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceSecretRevealValidatorLogConstant {

    private DeviceSecretRevealValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String REVEAL_BUDGET_SPENT = "Secret reveal refused, budget spent: reveals={}, budget={}";
    public static final String FILEVAULT_KEY_NOT_ESCROWED = "No FileVault recovery key escrowed that counts: deviceId={}, "
            + "staleKeyStored={}";
    public static final String CURRENT_KEY_USABLE_CHECKING =
            "Checking whether the current FileVault recovery key counts: deviceId={}";
    public static final String CURRENT_KEY_USABLE_CHECKED =
            "Checked whether the current FileVault recovery key counts: deviceId={}, usable={}";
    public static final String RECOVERY_KEY_MALFORMED = "Opened FileVault recovery key is not in the recovery key "
            + "format: deviceId={}, fileVaultKeyId={}";
}
