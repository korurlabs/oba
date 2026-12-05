package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Values of compliance asset discovery: external id formats, display texts of finds and the
 * schedule of the daily sync.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoveryConstant {

    private ComplianceDiscoveryConstant() {
        // Private constructor to prevent instantiation
    }

    // --- External ids ---
    // A subscription's external id, the way Azure writes the id of a subscription.
    public static final String AZURE_SUBSCRIPTION_EXTERNAL_ID_PREFIX = "/subscriptions/";
    // Joins the type and the external id of a find into one key while merging.
    public static final String MERGE_KEY_SEPARATOR = "|";

    // --- GitHub ---
    // GitHub's owner type of an organization account.
    public static final String GITHUB_OWNER_TYPE_ORGANIZATION = "Organization";
    public static final String GITHUB_TOPIC_TAG_VALUE = "";

    // --- Detail texts ---
    public static final String DETAIL_PRIVATE = "private";
    public static final String DETAIL_PUBLIC = "public";
    public static final String DETAIL_ARCHIVED = "archived";
    public static final String DETAIL_SEPARATOR = " · ";

    // --- Schedule ---
    /**
     * Property of the cron of the daily sync, with its default after the colon: 05:00, after the
     * 04:30 check of the Azure connections.
     */
    public static final String SYNC_CRON_PROPERTY = "${scheduling.compliance-discovery.cron:0 0 5 * * *}";
}
