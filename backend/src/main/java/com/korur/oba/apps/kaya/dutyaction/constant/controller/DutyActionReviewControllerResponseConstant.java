package com.korur.oba.apps.kaya.dutyaction.constant.controller;

/**
 * Purpose:
 * Holds the response messages of the controller through which the reviewer agent reads proposed actions.
 *
 * Bigger picture:
 * The reviewer agent reads them in the response envelope of a successful request, next to the proposed action.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public final class DutyActionReviewControllerResponseConstant {

    private DutyActionReviewControllerResponseConstant() {
    }

    public static final String RESPONSE_PROPOSED_ACTION_RETRIEVED = "Proposed action retrieved successfully";
}
