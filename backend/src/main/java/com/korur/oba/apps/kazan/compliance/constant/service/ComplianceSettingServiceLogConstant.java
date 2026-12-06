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
 * @updated 2026-12-06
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
}
