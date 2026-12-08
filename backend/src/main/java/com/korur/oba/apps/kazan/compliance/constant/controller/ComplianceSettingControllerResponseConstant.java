package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceSettingController} puts in its
 * successful responses.
 *
 * Bigger picture:
 * Keeps the settings endpoints free of inline string literals, so every client sees the
 * same wording. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceSettingControllerResponseConstant {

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
    private ComplianceSettingControllerResponseConstant() {
    }

    // Message of a successful read of the settings.
    public static final String RESPONSE_COMPLIANCE_SETTING_RETRIEVED = "Compliance settings retrieved successfully";

    // Message of a successful change of the settings.
    public static final String RESPONSE_COMPLIANCE_SETTING_UPDATED = "Compliance settings updated successfully";
}
