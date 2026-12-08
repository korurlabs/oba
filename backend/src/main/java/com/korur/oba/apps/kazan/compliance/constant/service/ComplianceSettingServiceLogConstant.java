package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link
 * com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl} and its query service write when
 * the key prefixes are saved or read.
 *
 * Bigger picture:
 * Prefixes make up the keys that audit records cite, so every settings change is logged with the user, the
 * organization and the prefixes in force. Each single prefix change is logged by the key sequence service. Final
 * with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
public final class ComplianceSettingServiceLogConstant {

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
    private ComplianceSettingServiceLogConstant() {
    }

    // Logged when an admin starts to save the key prefixes.
    public static final String SETTINGS_UPDATING = "Updating compliance settings: userId={}, organizationId={}";

    // Logged after the key prefixes are saved, with the prefixes now in force.
    public static final String SETTINGS_UPDATED = "Compliance settings updated: organizationId={}, controlPrefix={}, "
            + "riskPrefix={}, assetPrefix={}, evidencePrefix={}, policyPrefix={}";

    // Logged when the settings screen asks for the key prefixes.
    public static final String SETTINGS_READING = "Reading compliance settings: organizationId={}";

    // Logged after the key prefixes are read.
    public static final String SETTINGS_READ = "Compliance settings read: organizationId={}";
}
