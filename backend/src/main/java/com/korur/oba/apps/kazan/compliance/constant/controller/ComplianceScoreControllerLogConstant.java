package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceScoreController} writes
 * when a score or trend request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the score endpoints free of inline string literals and pairs each request
 * line with a completion line for tracing. Final with a private constructor, since it
 * only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceScoreControllerLogConstant {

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
    private ComplianceScoreControllerLogConstant() {
    }

    // Logged when a request for the current score arrives.
    public static final String COMPLIANCE_SCORE_GET_REQUEST = "Received request to get the compliance score";

    // Logged when a request for the current score completes.
    public static final String COMPLIANCE_SCORE_GET_COMPLETED = "Get compliance score request completed";

    // Logged when a request for the score trend arrives.
    public static final String COMPLIANCE_SCORE_TREND_REQUEST = "Received request to get the compliance score trend";

    // Logged when a request for the score trend completes.
    public static final String COMPLIANCE_SCORE_TREND_COMPLETED = "Get compliance score trend request completed";
}
