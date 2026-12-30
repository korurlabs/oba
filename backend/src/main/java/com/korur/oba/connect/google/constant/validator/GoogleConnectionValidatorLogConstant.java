package com.korur.oba.connect.google.constant.validator;

/**
 * Purpose:
 * Log messages of the Google connection checks. They name settings only, never a value.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public final class GoogleConnectionValidatorLogConstant {

    private GoogleConnectionValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECKING_SETTINGS = "Checking the settings of the Google connection";
    public static final String SETTINGS_CHECKED = "Settings of the Google connection checked";
    public static final String CONNECTION_OFF = "The Google connection is off, none of its settings is set";
    public static final String NOT_CONFIGURED =
            "The Google connection cannot be used, these settings are missing or invalid: {}";
}
