package com.korur.oba.apps.kaya.dutyaction.constant.controller;

/**
 * Purpose:
 * Holds the log messages of the controller through which the reviewer agent reads proposed actions.
 *
 * Bigger picture:
 * They carry ids only, because the texts of a proposal may repeat what a customer wrote. The request line calls the
 * caller a user: only the service checks that it is the reviewer agent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public final class DutyActionReviewControllerLogConstant {

    private DutyActionReviewControllerLogConstant() {
    }

    public static final String REVIEW_READ_REQUEST = "Request of user {} for proposed action {}";
    public static final String REVIEW_READ_COMPLETED = "Returned proposed action {} to reviewer agent {}";
}
