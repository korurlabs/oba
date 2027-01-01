package com.korur.oba.apps.kaya.dutyaction.constant.controller;

/**
 * Purpose:
 * Holds the response messages of the controller through which the reviewer agent reads and judges proposed actions.
 *
 * Bigger picture:
 * The reviewer agent reads them in the response envelope of a successful request. A read has the proposed action next
 * to its message; a stored verdict has the message only.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionReviewControllerResponseConstant {

    private DutyActionReviewControllerResponseConstant() {
    }

    public static final String RESPONSE_PROPOSED_ACTION_RETRIEVED = "Proposed action retrieved successfully";
    public static final String RESPONSE_VERDICT_STORED = "Verdict on proposed action stored successfully";
}
