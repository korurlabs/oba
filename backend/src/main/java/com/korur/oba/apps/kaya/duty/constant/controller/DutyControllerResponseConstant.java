package com.korur.oba.apps.kaya.duty.constant.controller;

/**
 * Purpose:
 * Holds the response messages for duty controller operations.
 *
 * Bigger picture:
 * The caller of the API reads them in the response envelope of a successful request, next to the duty.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
public final class DutyControllerResponseConstant {

    private DutyControllerResponseConstant() {
    }

    public static final String RESPONSE_DUTY_RETRIEVED = "Duty retrieved successfully";
    public static final String RESPONSE_DUTY_CREATED = "Duty created successfully";
}
