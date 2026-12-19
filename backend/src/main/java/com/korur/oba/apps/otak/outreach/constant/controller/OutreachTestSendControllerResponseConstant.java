package com.korur.oba.apps.otak.outreach.constant.controller;

/**
 * Response message constants for outreach test send controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OutreachTestSendControllerResponseConstant {

    private OutreachTestSendControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_OUTREACH_TEST_LIST_RETRIEVED = "Outreach test sends retrieved successfully";
    public static final String RESPONSE_OUTREACH_TEST_SENT = "Outreach test sent successfully";
    public static final String RESPONSE_OUTREACH_CONVERTED_TO_TEST_SEND = "Outreach converted into a test send successfully";
}
