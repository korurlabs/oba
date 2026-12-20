package com.korur.oba.connect.apple.constant.config;

/**
 * Log messages of the platform Apple configuration.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConfigLogConstant {

    private AppleConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECKING_PLATFORM_SETTINGS = "Checking the platform Apple configuration";
    public static final String PLATFORM_SETTINGS_CHECKED =
            "Checked the platform Apple configuration: MDM vendor {}, device paths {}";
    public static final String MDM_VENDOR_ENABLED = "MDM vendor identity read: APNs requests can be signed";
    public static final String MDM_VENDOR_DISABLED = "MDM vendor identity not configured: ULAK_MDM_VENDOR_CERTIFICATE "
            + "and ULAK_MDM_VENDOR_KEY are empty, so no APNs request can be signed";
    public static final String ACME_ENABLED = "Ulak device paths on under {}";
    public static final String ACME_DISABLED = "Ulak device paths off: ULAK_ACME_BASE_URL is empty, so every device "
            + "request is refused";
}
