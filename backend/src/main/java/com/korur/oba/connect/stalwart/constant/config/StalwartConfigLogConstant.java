package com.korur.oba.connect.stalwart.constant.config;

/**
 * Log messages of the Stalwart configuration.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartConfigLogConstant {

    private StalwartConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String INTEGRATION_ENABLED = "Stalwart integration enabled: Oba can open mail";
    public static final String INTEGRATION_DISABLED =
            "Stalwart integration disabled: no internal URL is set, so mail answers 503";
}
