package com.korur.oba.apps.otak.outreach.constant.service;

/**
 * Log message constants for outreach test send service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OutreachTestSendServiceLogConstant {

    private OutreachTestSendServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String LISTING_TEST_SENDS = "Listing outreach test sends: outreachId={}, organizationId={}";
    public static final String TEST_SENDS_LISTED = "Outreach test sends listed: outreachId={}, count={}";
    public static final String MAPPING_TEST_SENDS = "Mapping outreach test sends: count={}";
    public static final String TEST_SENDS_MAPPED = "Outreach test sends mapped: count={}";
}
