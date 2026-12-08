package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the response messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceFrameworkController} returns to the client.
 *
 * Bigger picture:
 * Keeps the framework endpoint free of inline string literals. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceFrameworkControllerResponseConstant {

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
    private ComplianceFrameworkControllerResponseConstant() {
    }

    // Returned with the framework list.
    public static final String RESPONSE_FRAMEWORK_LIST_RETRIEVED = "Compliance frameworks retrieved successfully";
}
