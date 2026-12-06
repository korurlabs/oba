package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the defaults, rules and validation messages of the compliance settings of an
 * organization. The rules repeat the column defaults and check constraints of
 * kazan.compliance_settings, so a request that passes validation also fits the database.
 *
 * Bigger picture:
 * Read by the settings service, its request DTO and the key generation of controls,
 * risks, assets and evidence, which all take their prefix and counter from the
 * settings row. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceSettingConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     */
    private ComplianceSettingConstant() {
    }

    // Control key prefix of an organization that has set none or has no settings row, the column default.
    public static final String DEFAULT_CONTROL_KEY_PREFIX = "KCTL";

    // Risk key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_RISK_KEY_PREFIX = "KRSK";

    // Asset key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_ASSET_KEY_PREFIX = "KAST";

    // Evidence key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_EVIDENCE_KEY_PREFIX = "KEVD";

    // Key counter of an organization without a settings row, the column default of all four counters.
    public static final int DEFAULT_KEY_COUNTER = 0;

    // Shape of every key prefix (controls, risks, assets, evidence), the same as the column checks,
    // without a hyphen so a key splits at its one hyphen.
    public static final String KEY_PREFIX_PATTERN = "^[A-Z][A-Z0-9]{1,9}$";

    // Every organization numbers its controls under a prefix.
    public static final String CONTROL_KEY_PREFIX_REQUIRED_MESSAGE = "Control key prefix is required";

    // Explains the column check on the control key prefix.
    public static final String CONTROL_KEY_PREFIX_PATTERN_MESSAGE = "Control key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";

    // Explains the column check on the risk key prefix.
    public static final String RISK_KEY_PREFIX_PATTERN_MESSAGE = "Risk key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";

    // Explains the column check on the evidence key prefix.
    public static final String EVIDENCE_KEY_PREFIX_PATTERN_MESSAGE = "Evidence key prefix must be 2 to 10 "
            + "upper-case letters and digits, starting with a letter";

    // Explains the column check on the asset key prefix.
    public static final String ASSET_KEY_PREFIX_PATTERN_MESSAGE = "Asset key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
}
