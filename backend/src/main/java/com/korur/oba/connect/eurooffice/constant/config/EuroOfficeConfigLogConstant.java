package com.korur.oba.connect.eurooffice.constant.config;

/**
 * Log messages of the Euro Office integration's configuration.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EuroOfficeConfigLogConstant {

    private EuroOfficeConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String INTEGRATION_ENABLED = "Euro Office integration enabled: documents open in the editor";
    public static final String INTEGRATION_DISABLED =
            "Euro Office integration disabled: one of the oba.integrations.euro-office URLs is blank or the JWT "
                    + "secret is shorter than {} bytes, so no document opens in the editor";
}
