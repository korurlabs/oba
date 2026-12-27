package com.korur.oba.apps.otak.fact.constant.controller;

/**
 * Purpose:
 * Holds the log messages for fact controller operations.
 *
 * Bigger picture:
 * They mark the arrival and the completion of a request. The ids of the fact, or for the list the number of facts, are
 * in the messages of the service.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class FactControllerLogConstant {

    private FactControllerLogConstant() {
    }

    public static final String FACT_PROPOSE_REQUEST = "Received request to propose fact";
    public static final String FACT_PROPOSE_COMPLETED = "Propose fact request completed";
    public static final String FACT_VERSION_APPROVE_REQUEST = "Received request to approve fact version";
    public static final String FACT_VERSION_APPROVE_COMPLETED = "Approve fact version request completed";
    public static final String FACT_VERSION_RETIRE_REQUEST = "Received request to retire fact version";
    public static final String FACT_VERSION_RETIRE_COMPLETED = "Retire fact version request completed";
    public static final String FACT_LIST_REQUEST = "Received request to list facts";
    public static final String FACT_LIST_COMPLETED = "List facts request completed";
    public static final String VALID_FACT_GET_REQUEST = "Received request to get valid fact";
    public static final String VALID_FACT_GET_COMPLETED = "Get valid fact request completed";
    public static final String VALID_PUBLIC_FACT_GET_REQUEST = "Received request to get valid public fact";
    public static final String VALID_PUBLIC_FACT_GET_COMPLETED = "Get valid public fact request completed";
}
