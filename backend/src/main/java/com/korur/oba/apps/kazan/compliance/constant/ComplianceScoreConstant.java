package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Field names and limits of the compliance score domain.
 */
public final class ComplianceScoreConstant {

    private ComplianceScoreConstant() {
        // Private constructor to prevent instantiation
    }


    /**
     * Field name constant for organization ID.
     */
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    /**
     * Shortest trend window: today only.
     */
    public static final int MIN_TREND_DAYS = 1;

    /**
     * Longest trend window, one year, which bounds the snapshots one trend read loads.
     */
    public static final int MAX_TREND_DAYS = 365;

    /**
     * Trend window used when the client names none.
     */
    public static final int DEFAULT_TREND_DAYS = 30;
}
