package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceFrameworkController} writes when a framework
 * request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the framework endpoint free of inline string literals and pairs each request
 * line with a completion line for tracing. Final with a private constructor, since it
 * only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceFrameworkControllerLogConstant {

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
    private ComplianceFrameworkControllerLogConstant() {
    }

    // Logged when a framework list request arrives.
    public static final String FRAMEWORK_LIST_REQUEST = "Received request to list compliance frameworks";

    // Logged when a framework list request completes.
    public static final String FRAMEWORK_LIST_COMPLETED = "List compliance frameworks request completed";
}
