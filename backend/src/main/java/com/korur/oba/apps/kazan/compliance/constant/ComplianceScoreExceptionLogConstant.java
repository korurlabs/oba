package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written when the compliance score cannot be recalculated.
 *
 * Bigger picture:
 * A missing score row means the recalculation ran without the scoring lock, which is
 * a programming error; the message says so, so the cause is clear from the log alone.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public final class ComplianceScoreExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     */
    private ComplianceScoreExceptionLogConstant() {
    }

    // Logged when the score row is missing where the scoring lock should have created it.
    public static final String COMPLIANCE_SCORE_ROW_MISSING = "Compliance score row missing for organization {}: "
            + "the scoring lock was not taken before the recalculation";
}
