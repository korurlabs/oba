package com.korur.oba.shrine.device.constant.helper;

/**
 * Purpose:
 * Log messages of the values the device domain works out from a Mac. They give flags only, never a key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceHelperLogConstant {

    private DeviceHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FILEVAULT_KEY_MISSING_JUDGING =
            "Judging whether an encrypted Mac lacks an escrowed key: keyEscrowed={}";
    public static final String FILEVAULT_KEY_MISSING_JUDGED =
            "Judged whether an encrypted Mac lacks an escrowed key: keyMissing={}";
    public static final String STEP_STARTING = "Starting a device value step: step={}";
    public static final String STEP_FINISHED = "Finished a device value step: step={}";
}
