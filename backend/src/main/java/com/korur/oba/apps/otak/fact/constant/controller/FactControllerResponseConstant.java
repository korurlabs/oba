package com.korur.oba.apps.otak.fact.constant.controller;

/**
 * Purpose:
 * Holds the response messages for fact controller operations.
 *
 * Bigger picture:
 * The caller of the API reads them in the response envelope of a successful request, next to the fact version or the
 * page of facts.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class FactControllerResponseConstant {

    private FactControllerResponseConstant() {
    }

    public static final String RESPONSE_FACT_PROPOSED = "Fact proposed successfully";
    public static final String RESPONSE_FACT_VERSION_APPROVED = "Fact version approved successfully";
    public static final String RESPONSE_FACT_VERSION_RETIRED = "Fact version retired successfully";
    public static final String RESPONSE_FACT_LIST_RETRIEVED = "Facts retrieved successfully";
    public static final String RESPONSE_VALID_FACT_RETRIEVED = "Valid fact retrieved successfully";
    public static final String RESPONSE_VALID_PUBLIC_FACT_RETRIEVED = "Valid public fact retrieved successfully";
}
