package com.korur.oba.apps.otak.outreach.constant.controller;

/**
 * Log message constants for outreach test send controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OutreachTestSendControllerLogConstant {

    private OutreachTestSendControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String OUTREACH_TEST_LIST_REQUEST = "Received request to list outreach test sends";
    public static final String OUTREACH_TEST_LIST_COMPLETED = "List outreach test sends request completed: count={}";
    public static final String OUTREACH_TEST_SEND_REQUEST = "Received request to send an outreach test";
    public static final String OUTREACH_TEST_SEND_COMPLETED = "Send outreach test request completed";
    public static final String OUTREACH_TEST_CONVERSION_REQUEST = "Received request to convert an outreach into a test send";
    public static final String OUTREACH_TEST_CONVERSION_COMPLETED = "Convert outreach into a test send request completed";
}
