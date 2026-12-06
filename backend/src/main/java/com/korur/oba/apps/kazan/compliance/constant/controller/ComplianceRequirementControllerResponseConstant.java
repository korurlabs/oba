package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the response messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRequirementController} returns to the client.
 *
 * Bigger picture:
 * Keeps the requirement endpoints free of inline string literals. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRequirementControllerResponseConstant {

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
    private ComplianceRequirementControllerResponseConstant() {
    }

    // Returned with the requirement list.
    public static final String RESPONSE_REQUIREMENT_LIST_RETRIEVED = "Compliance requirements retrieved successfully";

    // Returned after a requirement's applicability is set.
    public static final String RESPONSE_APPLICABILITY_UPDATED = "Requirement applicability updated successfully";
}
