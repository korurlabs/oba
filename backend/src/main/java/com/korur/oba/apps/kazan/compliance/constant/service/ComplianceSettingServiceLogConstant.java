package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}
 * writes when it hands out a control number or changes the key prefix.
 *
 * Bigger picture:
 * Control keys are permanent, so every number handed out and every prefix change is
 * logged to explain later where a key came from. Final with a private constructor,
 * since it only holds constants.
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

    // Logged after the organization's counter hands out the next control number.
    public static final String CONTROL_NUMBER_ISSUED = "Control number issued: organizationId={}, number={}";

    // Logged after the key prefix of new controls changes, with the old and the new prefix.
    public static final String CONTROL_KEY_PREFIX_CHANGED = "Control key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";
}
