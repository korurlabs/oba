package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceScoreController} puts in its
 * successful responses.
 *
 * Bigger picture:
 * Keeps the score endpoints free of inline string literals, so every client sees the
 * same wording. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceScoreControllerResponseConstant {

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
    private ComplianceScoreControllerResponseConstant() {
    }

    // Message of a successful read of the current score.
    public static final String RESPONSE_COMPLIANCE_SCORE_RETRIEVED = "Compliance score retrieved successfully";

    // Message of a successful read of the score trend.
    public static final String RESPONSE_COMPLIANCE_SCORE_TREND_RETRIEVED = "Compliance score trend retrieved successfully";
}
