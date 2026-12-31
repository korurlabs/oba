package com.korur.oba.connect.google.constant.validator;

/**
 * Purpose:
 * Log messages of the Google connection checks. They name settings and calls only, never a value or a token.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-31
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
    public static final String CHECKING_REPORT_SETTING = "Checking the setting of the Analytics report";
    public static final String REPORT_SETTING_CHECKED = "Setting of the Analytics report checked";
    public static final String CHECKING_PROPERTY_ID = "Checking the shape of the Analytics property id";
    public static final String PROPERTY_ID_CHECKED = "Shape of the Analytics property id checked, malformed: {}";
    public static final String REPORT_NOT_CONFIGURED =
            "The Analytics report cannot be used, this setting is missing or invalid: {}";
    public static final String CHECKING_TOKEN = "Checking the token in Google's answer to the call: {}";
    public static final String TOKEN_CHECKED = "Token in Google's answer checked for the call: {}";
    public static final String TOKEN_UNUSABLE = "Google's answer holds no usable token, call: {}";
}
