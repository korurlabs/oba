package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the prefix rule and the validation messages of an organization's compliance
 * settings. The rule repeats the check constraint on the prefix of kazan.key_sequences,
 * so the request and the table agree.
 *
 * Bigger picture:
 * Read by the settings request, which an admin sends to change the prefixes of controls,
 * risks, assets, evidence and policies. The default prefixes live with the key kinds in
 * {@link com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind}. Final with a private
 * constructor, since it only holds constants.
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
