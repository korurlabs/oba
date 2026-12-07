package com.korur.oba.apps.kazan.compliance.constant;

import java.time.Duration;

/**
 * Values of compliance asset discovery: external id formats, display texts of finds and the
 * schedule of the daily sync.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoveryConstant {

    private ComplianceDiscoveryConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Entity fields, for specifications and sorts ---
    public static final String FIELD_SOURCE = "source";
    public static final String FIELD_DISCOVERY_STATUS = "discoveryStatus";
    public static final String FIELD_RESOURCE_TYPE = "resourceType";
    public static final String FIELD_FIRST_SEEN_AT = "firstSeenAt";
    public static final String FIELD_LAST_SEEN_AT = "lastSeenAt";

    // --- Column lengths ---
    public static final int EXTERNAL_ID_MAX_LENGTH = 1024;
    public static final int RESOURCE_NAME_MAX_LENGTH = 255;
    public static final int RESOURCE_GROUP_MAX_LENGTH = 255;
    public static final int REGION_MAX_LENGTH = 64;
    public static final int DETAIL_MAX_LENGTH = 255;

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

    // --- Locations of new finds ---
    public static final String LOCATION_AZURE = "Azure";
    public static final String LOCATION_GITHUB = "GitHub";
    public static final String LOCATION_SEPARATOR = " ";

    // --- Sync state ---
    // A claim older than this is taken over: the sync that held it died without releasing it.
    public static final Duration CLAIM_STALE_AFTER = Duration.ofMinutes(15);
    // The last error stored for a failure that carries no error code of its own.
    public static final String ERROR_UNEXPECTED = "UNEXPECTED";
    public static final int LAST_ERROR_MAX_LENGTH = 255;
    // Unchanged finds marked as seen per statement, well below the bind parameter limit of PostgreSQL.
    public static final int SEEN_BATCH_SIZE = 1000;

    // --- Review ---
    public static final int REVIEW_ASSET_IDS_MAX_SIZE = 200;
    public static final int REVIEW_NOTE_MAX_LENGTH = 1000;
    public static final int OWNER_ROLE_MAX_LENGTH = 100;
    public static final String REVIEW_ASSET_IDS_REQUIRED_MESSAGE = "Select at least one asset to review";
    public static final String REVIEW_ASSET_IDS_SIZE_MESSAGE = "Review at most 200 assets at once";
    public static final String REVIEW_ASSET_ID_REQUIRED_MESSAGE = "Asset IDs must not be null";
    // Refuses a null entry in the list of assets to review.
    public static final String REVIEW_ASSET_REQUIRED_MESSAGE = "Assets to review must not be null";
    public static final String REVIEW_STATUS_REQUIRED_MESSAGE = "Discovery status is required";
    public static final String OWNER_ROLE_SIZE_MESSAGE = "Owner role must be at most 100 characters";
    public static final String REVIEW_NOTE_SIZE_MESSAGE = "Review note must be at most 1000 characters";

    // --- Schedule ---
    /**
     * Property of the cron of the daily sync, with its default after the colon: 05:00, after the
     * 04:30 check of the Azure connections.
     */
    public static final String SYNC_CRON_PROPERTY = "${scheduling.compliance-discovery.cron:0 0 5 * * *}";
}
