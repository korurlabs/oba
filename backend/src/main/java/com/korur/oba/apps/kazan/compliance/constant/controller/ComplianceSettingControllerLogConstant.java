package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceSettingController} writes
 * when a settings request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the settings endpoints free of inline string literals and pairs each request
 * line with a completion line for tracing. Final with a private constructor, since it
 * only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceSettingControllerLogConstant {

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
    private ComplianceSettingControllerLogConstant() {
    }

    // Logged when a request to read the settings arrives.
    public static final String COMPLIANCE_SETTING_GET_REQUEST = "Received request to get compliance settings";

    // Logged when a request to read the settings completes.
    public static final String COMPLIANCE_SETTING_GET_COMPLETED = "Get compliance settings request completed";

    // Logged when a request to change the settings arrives.
    public static final String COMPLIANCE_SETTING_UPDATE_REQUEST = "Received request to update compliance settings";

    // Logged when a request to change the settings completes.
    public static final String COMPLIANCE_SETTING_UPDATE_COMPLETED = "Update compliance settings request completed";
}
