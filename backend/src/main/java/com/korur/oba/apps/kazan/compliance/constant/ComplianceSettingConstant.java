package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Defaults, rules and validation messages of the compliance settings of an
 * organization. The rules repeat the column defaults and check constraints of
 * kazan.compliance_settings.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceSettingConstant {

    private ComplianceSettingConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Control key prefix of an organization that has set none, the column default.
     * An organization without a settings row also reads as this prefix.
     */
    public static final String DEFAULT_CONTROL_KEY_PREFIX = "KCTL";

    /**
     * Control key counter of an organization without a settings row, the column
     * default.
     */
    public static final int DEFAULT_CONTROL_KEY_COUNTER = 0;

    /**
     * Shape of a control key prefix, the same as the check constraint on the column:
     * 2 to 10 upper-case letters and digits, starting with a letter. No hyphen, so a
     * key splits at its one hyphen.
     */
    public static final String CONTROL_KEY_PREFIX_PATTERN = "^[A-Z][A-Z0-9]{1,9}$";

    public static final String CONTROL_KEY_PREFIX_REQUIRED_MESSAGE = "Control key prefix is required";
    public static final String CONTROL_KEY_PREFIX_PATTERN_MESSAGE = "Control key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
}
