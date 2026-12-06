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
     * Risk key prefix of an organization that has set none, the column default.
     */
    public static final String DEFAULT_RISK_KEY_PREFIX = "RSK";

    /**
     * Asset key prefix of an organization that has set none, the column default.
     */
    public static final String DEFAULT_ASSET_KEY_PREFIX = "BM";

    /**
     * Evidence key prefix of an organization that has set none, the column default.
     */
    public static final String DEFAULT_EVIDENCE_KEY_PREFIX = "BW";

    /**
     * Key counter of an organization without a settings row, the column default of
     * the control, risk, asset and evidence counters.
     */
    public static final int DEFAULT_KEY_COUNTER = 0;

    /**
     * Shape of every key prefix (controls, risks, assets, evidence), the same as the
     * check constraints on the columns: 2 to 10 upper-case letters and digits, starting
     * with a letter. No hyphen, so a key splits at its one hyphen.
     */
    public static final String KEY_PREFIX_PATTERN = "^[A-Z][A-Z0-9]{1,9}$";

    public static final String CONTROL_KEY_PREFIX_REQUIRED_MESSAGE = "Control key prefix is required";
    public static final String CONTROL_KEY_PREFIX_PATTERN_MESSAGE = "Control key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
    public static final String RISK_KEY_PREFIX_PATTERN_MESSAGE = "Risk key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
    public static final String EVIDENCE_KEY_PREFIX_PATTERN_MESSAGE = "Evidence key prefix must be 2 to 10 "
            + "upper-case letters and digits, starting with a letter";
    public static final String ASSET_KEY_PREFIX_PATTERN_MESSAGE = "Asset key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
}
