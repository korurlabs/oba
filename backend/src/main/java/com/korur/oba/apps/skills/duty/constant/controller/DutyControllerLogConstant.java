package com.korur.oba.apps.skills.duty.constant.controller;

/**
 * Purpose:
 * Holds the log messages for duty controller operations.
 *
 * Bigger picture:
 * They mark the arrival and the completion of a request. The id of a duty, and the paging values and the count of a
 * list, are in the messages of the service; the name and the goal of a duty and the texts of its journal are never
 * logged.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
public final class DutyControllerLogConstant {

    private DutyControllerLogConstant() {
    }

    public static final String DUTY_GET_REQUEST = "Received request to get duty";
    public static final String DUTY_GET_COMPLETED = "Get duty request completed";
    public static final String DUTY_CREATE_REQUEST = "Received request to create duty";
    public static final String DUTY_CREATE_COMPLETED = "Create duty request completed";
    public static final String DUTY_UPDATE_REQUEST = "Received request to update duty";
    public static final String DUTY_UPDATE_COMPLETED = "Update duty request completed";
    public static final String DUTY_START_REQUEST = "Received request to start duty";
    public static final String DUTY_START_COMPLETED = "Start duty request completed";
    public static final String DUTY_STOP_REQUEST = "Received request to stop duty";
    public static final String DUTY_STOP_COMPLETED = "Stop duty request completed";
    public static final String DUTY_LIST_REQUEST = "Received request to list the duties";
    public static final String DUTY_LIST_COMPLETED = "List duties request completed";
    public static final String DUTY_JOURNAL_REQUEST = "Received request to list the journal of a duty";
    public static final String DUTY_JOURNAL_COMPLETED = "List journal of a duty request completed";
}
