package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRequirementController} writes when a
 * requirement request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the requirement endpoints free of inline string literals and pairs each
 * request line with a completion line for tracing. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRequirementControllerLogConstant {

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
    private ComplianceRequirementControllerLogConstant() {
    }

    // Logged when a requirement list request arrives.
    public static final String REQUIREMENT_LIST_REQUEST = "Received request to list compliance requirements";

    // Logged when a requirement list request completes.
    public static final String REQUIREMENT_LIST_COMPLETED = "List compliance requirements request completed";

    // Logged when a request to set a requirement's applicability arrives.
    public static final String APPLICABILITY_REQUEST = "Received request to set requirement applicability";

    // Logged when a request to set a requirement's applicability completes.
    public static final String APPLICABILITY_COMPLETED = "Set requirement applicability request completed";
}
