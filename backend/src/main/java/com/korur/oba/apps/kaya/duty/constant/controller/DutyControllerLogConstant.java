package com.korur.oba.apps.kaya.duty.constant.controller;

/**
 * Purpose:
 * Holds the log messages for duty controller operations.
 *
 * Bigger picture:
 * They mark the arrival and the completion of a request. The id of the duty is in the messages of the service; the
 * name and the goal of a duty are never logged.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
public final class DutyControllerLogConstant {

    private DutyControllerLogConstant() {
    }

    public static final String DUTY_GET_REQUEST = "Received request to get duty";
    public static final String DUTY_GET_COMPLETED = "Get duty request completed";
    public static final String DUTY_CREATE_REQUEST = "Received request to create duty";
    public static final String DUTY_CREATE_COMPLETED = "Create duty request completed";
}
