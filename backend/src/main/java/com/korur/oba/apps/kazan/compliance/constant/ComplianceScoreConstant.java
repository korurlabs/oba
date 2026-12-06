package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names and the trend window limits of the compliance score.
 *
 * Bigger picture:
 * Shared by the trend query request and the score services, which
 * keeps them free of string and number literals. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public final class ComplianceScoreConstant {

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
    private ComplianceScoreConstant() {
    }

    // Entity field that ties a score and its snapshots to one organization.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Shortest trend window: today only.
    public static final int MIN_TREND_DAYS = 1;

    // Longest trend window, one year, which bounds the snapshots one trend read loads.
    public static final int MAX_TREND_DAYS = 365;

    // Trend window used when the client names none.
    public static final int DEFAULT_TREND_DAYS = 30;
}
