package com.korur.oba.shrine.device.constant.validator;

/**
 * Purpose:
 * Log messages of the WARP profile rules. They name the device id only, never the Cloudflare team.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class DeviceWarpProfileValidatorLogConstant {

    private DeviceWarpProfileValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String NO_CLOUDFLARE_CONNECTION = "The organization has no Cloudflare connection, so the Mac "
            + "gets no WARP profile and loses one it still has: deviceId={}";
}
