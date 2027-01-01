package com.korur.oba.apps.kaya.dutyaction.constant.controller;

/**
 * Purpose:
 * Holds the log messages of the controller through which the reviewer agent reads and judges proposed actions.
 *
 * Bigger picture:
 * They carry ids only, because the texts of a proposal and the reason of a verdict may repeat what a customer wrote.
 * The request lines call the caller a user: only the services check that it is the reviewer agent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionReviewControllerLogConstant {

    private DutyActionReviewControllerLogConstant() {
    }

    public static final String REVIEW_READ_REQUEST = "Request of user {} for proposed action {}";
    public static final String REVIEW_READ_COMPLETED = "Returned proposed action {} to reviewer agent {}";
    public static final String VERDICT_GIVE_REQUEST = "Request of user {} to judge proposed action {}";
    public static final String VERDICT_GIVE_COMPLETED = "Stored the verdict on proposed action {} of reviewer agent {}";
}
