package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written when a risk value cannot be handled.
 *
 * Bigger picture:
 * A risk score outside 1 to 25 cannot come from the two 1 to 5 scales, so it means a
 * programming error; the message says so, so the cause is clear from the log alone.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
public final class ComplianceRiskExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private ComplianceRiskExceptionLogConstant() {
    }

    // Logged when a risk score falls in no level, which likelihood times impact on 1 to 5 scales cannot produce.
    public static final String COMPLIANCE_RISK_SCORE_OUT_OF_RANGE = "Risk score {} is outside 1 to 25: "
            + "likelihood times impact on two 1 to 5 scales cannot produce it";
}
