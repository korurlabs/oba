package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController} returns in
 * the standard response after a risk request succeeds.
 *
 * Bigger picture:
 * Keeps the risk endpoints free of inline string literals, so every success message
 * of the risk register is defined in one place. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRiskControllerResponseConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceRiskControllerResponseConstant() {
    }

    // Returned with the risk list.
    public static final String RESPONSE_RISK_LIST_RETRIEVED = "Risks retrieved successfully";

    // Returned after a risk is created.
    public static final String RESPONSE_RISK_CREATED = "Risk created successfully";

    // Returned after a risk is updated.
    public static final String RESPONSE_RISK_UPDATED = "Risk updated successfully";

    // Returned after a risk is deleted.
    public static final String RESPONSE_RISK_DELETED = "Risk deleted successfully";

    // Returned after a risk's asset links are replaced.
    public static final String RESPONSE_RISK_ASSETS_UPDATED = "Risk assets updated successfully";

    // Returned after a risk's requirement links are replaced.
    public static final String RESPONSE_RISK_REQUIREMENTS_UPDATED = "Risk requirements updated successfully";

    // Returned after a risk's vulnerability links are replaced.
    public static final String RESPONSE_RISK_VULNERABILITIES_UPDATED = "Risk vulnerabilities updated successfully";
}
