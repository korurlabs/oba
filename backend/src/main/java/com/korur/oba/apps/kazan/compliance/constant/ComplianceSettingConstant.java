package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the defaults, the prefix rules and the validation messages of an
 * organization's compliance settings. They repeat the column defaults and the check
 * constraints of kazan.compliance_settings, so the code and the table agree.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting}, the
 * settings request and the settings services, which number controls, risks, assets,
 * evidence and policies under these prefixes. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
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

    // Control key prefix of an organization that has set none; an organization without a settings row reads it too.
    public static final String DEFAULT_CONTROL_KEY_PREFIX = "KCTL";

    // Risk key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_RISK_KEY_PREFIX = "KRSK";

    // Asset key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_ASSET_KEY_PREFIX = "KAST";

    // Evidence key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_EVIDENCE_KEY_PREFIX = "KEVD";

    // Policy key prefix of an organization that has set none, the column default.
    public static final String DEFAULT_POLICY_KEY_PREFIX = "KPOL";

    // Counter of every key kind for an organization without a settings row, so its first key gets number 1.
    public static final int DEFAULT_KEY_COUNTER = 0;

    // Shape of every key prefix (controls, risks, assets, evidence, policies), the same as the column checks: 2 to 10
    // upper-case letters and digits, starting with a letter, without a hyphen so a key splits at its one hyphen.
    public static final String KEY_PREFIX_PATTERN = "^[A-Z][A-Z0-9]{1,9}$";

    // Shown when a settings request has no control key prefix.
    public static final String CONTROL_KEY_PREFIX_REQUIRED_MESSAGE = "Control key prefix is required";

    // Shown when a control key prefix does not match the prefix rule.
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

    // Explains the column check on the policy key prefix.
    public static final String POLICY_KEY_PREFIX_PATTERN_MESSAGE = "Policy key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
}
