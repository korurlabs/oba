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
    public static final String SENDING_TEST = "Sending outreach test: outreachId={}, organizationId={}, mailSenderId={}";
    public static final String OUTREACH_TEST_SENT = "Outreach test sent: outreachId={}, organizationId={}, mailSenderId={}, userId={}";
    public static final String OUTREACH_TEST_SEND_FAILED = "Outreach test send failed at Microsoft Graph, nothing stored: outreachId={}, organizationId={}, mailSenderId={}";
    public static final String OUTREACH_TEST_SEND_RECORD_FAILED = "Outreach test went out but its record was not stored: outreachId={}, organizationId={}, mailSenderId={}, sentTo={}";
    public static final String CONVERTING_OUTREACH = "Converting outreach into a test send: outreachId={}, targetOutreachId={}, organizationId={}";
    public static final String OUTREACH_CONVERTED = "Outreach converted into a test send and deleted: outreachId={}, targetOutreachId={}, organizationId={}, testSendId={}, mailId={}, userId={}";
    public static final String OUTREACH_CONVERSION_FAILED = "Outreach conversion into a test send failed, rolled back: outreachId={}, targetOutreachId={}, organizationId={}";
}
