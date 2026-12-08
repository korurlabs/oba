package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link
 * com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl} writes when it issues a number or
 * changes a key prefix.
 *
 * Bigger picture:
 * Numbers and prefixes make up the keys that audit records cite, so every issued number and every prefix change is
 * logged with the organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-07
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

    // Logged when the counter hands out the next control number.
    public static final String CONTROL_NUMBER_ISSUED = "Control number issued: organizationId={}, number={}";

    // Logged when the counter hands out the next risk number.
    public static final String RISK_NUMBER_ISSUED = "Risk number issued: organizationId={}, number={}";

    // Logged when the counter hands out the next asset number.
    public static final String ASSET_NUMBER_ISSUED = "Asset number issued: organizationId={}, number={}";

    // Logged when the counter hands out the next evidence number.
    public static final String EVIDENCE_NUMBER_ISSUED = "Evidence number issued: organizationId={}, number={}";

    // Logged when the counter hands out the next playbook number.
    public static final String PLAYBOOK_NUMBER_ISSUED = "Playbook number issued: organizationId={}, number={}";

    // Logged when a create asks the counter for the next playbook number.
    public static final String PLAYBOOK_NUMBER_ISSUING = "Issuing playbook number: organizationId={}";

    // Logged when a create asks for the playbook key prefix.
    public static final String PLAYBOOK_KEY_PREFIX_READING = "Reading playbook key prefix: organizationId={}";

    // Logged after the playbook key prefix is read.
    public static final String PLAYBOOK_KEY_PREFIX_READ = "Playbook key prefix read: organizationId={}, prefix={}";

    // Logged when the counter hands out the next drill number.
    public static final String DRILL_NUMBER_ISSUED = "Drill number issued: organizationId={}, number={}";

    // Logged when a create asks the counter for the next drill number.
    public static final String DRILL_NUMBER_ISSUING = "Issuing drill number: organizationId={}";

    // Logged when a create asks for the drill key prefix.
    public static final String DRILL_KEY_PREFIX_READING = "Reading drill key prefix: organizationId={}";

    // Logged after the drill key prefix is read.
    public static final String DRILL_KEY_PREFIX_READ = "Drill key prefix read: organizationId={}, prefix={}";

    // Logged when the risk key prefix changes, with the old and new prefix.
    public static final String RISK_KEY_PREFIX_CHANGED = "Risk key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";

    // Logged when the asset key prefix changes, with the old and new prefix.
    public static final String ASSET_KEY_PREFIX_CHANGED = "Asset key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";

    // Logged when the evidence key prefix changes, with the old and new prefix.
    public static final String EVIDENCE_KEY_PREFIX_CHANGED = "Evidence key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";

    // Logged when the control key prefix changes, with the old and new prefix.
    public static final String CONTROL_KEY_PREFIX_CHANGED = "Control key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";

    // Logged when a create asks the counter for the next control number.
    public static final String CONTROL_NUMBER_ISSUING = "Issuing control number: organizationId={}";

    // Logged when a create asks the counter for the next risk number.
    public static final String RISK_NUMBER_ISSUING = "Issuing risk number: organizationId={}";

    // Logged when a create asks the counter for the next asset number.
    public static final String ASSET_NUMBER_ISSUING = "Issuing asset number: organizationId={}";

    // Logged when a create asks the counter for the next evidence number.
    public static final String EVIDENCE_NUMBER_ISSUING = "Issuing evidence number: organizationId={}";

    // Logged when an admin starts to save the key prefixes.
    public static final String SETTINGS_UPDATING = "Updating compliance settings: userId={}, organizationId={}";

    // Logged after the key prefixes are saved, with the prefixes now in force.
    public static final String SETTINGS_UPDATED = "Compliance settings updated: organizationId={}, controlPrefix={}, "
            + "riskPrefix={}, assetPrefix={}, evidencePrefix={}";

    // Logged when the settings screen asks for the key prefixes.
    public static final String SETTINGS_READING = "Reading compliance settings: organizationId={}";

    // Logged after the key prefixes are read.
    public static final String SETTINGS_READ = "Compliance settings read: organizationId={}";

    // Logged when a create or a key check asks for the control key prefix.
    public static final String CONTROL_KEY_PREFIX_READING = "Reading control key prefix: organizationId={}";

    // Logged after the control key prefix is read.
    public static final String CONTROL_KEY_PREFIX_READ = "Control key prefix read: organizationId={}, prefix={}";

    // Logged when a create asks for the risk key prefix.
    public static final String RISK_KEY_PREFIX_READING = "Reading risk key prefix: organizationId={}";

    // Logged after the risk key prefix is read.
    public static final String RISK_KEY_PREFIX_READ = "Risk key prefix read: organizationId={}, prefix={}";

    // Logged when a create asks for the asset key prefix.
    public static final String ASSET_KEY_PREFIX_READING = "Reading asset key prefix: organizationId={}";

    // Logged after the asset key prefix is read.
    public static final String ASSET_KEY_PREFIX_READ = "Asset key prefix read: organizationId={}, prefix={}";

    // Logged when a create asks for the evidence key prefix.
    public static final String EVIDENCE_KEY_PREFIX_READING = "Reading evidence key prefix: organizationId={}";

    // Logged after the evidence key prefix is read.
    public static final String EVIDENCE_KEY_PREFIX_READ = "Evidence key prefix read: organizationId={}, prefix={}";
}
