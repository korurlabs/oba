package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the defaults, the prefix rule and the validation messages of an
 * organization's compliance settings. They repeat the column defaults and the check
 * constraint of kazan.compliance_settings, so the code and the table agree.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting}, the
 * settings request and the settings services. Final with a private constructor,
 * since it only holds constants.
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

    // Key prefix of an organization that has set none; an organization without a settings row reads it too.
    public static final String DEFAULT_CONTROL_KEY_PREFIX = "KCTL";

    // Counter of an organization without a settings row, so its first control gets number 1.
    public static final int DEFAULT_CONTROL_KEY_COUNTER = 0;

    // 2 to 10 upper-case letters and digits, starting with a letter; no hyphen, so a key splits at its one hyphen.
    public static final String CONTROL_KEY_PREFIX_PATTERN = "^[A-Z][A-Z0-9]{1,9}$";

    // Shown when a settings request has no prefix.
    public static final String CONTROL_KEY_PREFIX_REQUIRED_MESSAGE = "Control key prefix is required";

    // Shown when a prefix does not match the prefix rule.
    public static final String CONTROL_KEY_PREFIX_PATTERN_MESSAGE = "Control key prefix must be 2 to 10 upper-case "
            + "letters and digits, starting with a letter";
}
