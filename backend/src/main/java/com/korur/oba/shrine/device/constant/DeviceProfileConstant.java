package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Keys and values of the InstallProfile and RemoveProfile command dictionaries Apple's MDM protocol
 * defines.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class DeviceProfileConstant {

    private DeviceProfileConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String KEY_REQUEST_TYPE = "RequestType";
    public static final String KEY_PAYLOAD = "Payload";
    public static final String KEY_IDENTIFIER = "Identifier";
    public static final String REQUEST_TYPE_INSTALL_PROFILE = "InstallProfile";
    public static final String REQUEST_TYPE_REMOVE_PROFILE = "RemoveProfile";
}
