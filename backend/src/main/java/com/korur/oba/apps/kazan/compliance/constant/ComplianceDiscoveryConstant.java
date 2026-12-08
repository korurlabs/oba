package com.korur.oba.apps.kazan.compliance.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;

// 4. Internal

/**
 * Purpose:
 * Holds the values of compliance asset discovery: field names and column lengths of the
 * discovery columns, external id formats, display texts of finds, the sync state, the review
 * limits and messages, and the schedule of the daily sync.
 *
 * Bigger picture:
 * Shared by the collectors, the discovery services, the review request and the scheduler, which
 * keeps those classes free of string and number literals. The lengths repeat the columns of
 * kazan.compliance_assets and kazan.compliance_discovery_sources. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-08
 */
public final class ComplianceDiscoveryConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    private ComplianceDiscoveryConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Where an asset comes from, for the source filter.
    public static final String FIELD_SOURCE = "source";

    // The review state of a find, for the tab filter.
    public static final String FIELD_DISCOVERY_STATUS = "discoveryStatus";

    // The kind of provider object, for the type filter.
    public static final String FIELD_RESOURCE_TYPE = "resourceType";

    // When a sync first found the asset, for sorting.
    public static final String FIELD_FIRST_SEEN_AT = "firstSeenAt";

    // When a sync last found the asset, for sorting and the missing filter.
    public static final String FIELD_LAST_SEEN_AT = "lastSeenAt";

    // The provider's stable id, for the external id filter and the search.
    public static final String FIELD_EXTERNAL_ID = "externalId";

    // The provider's name, for the search.
    public static final String FIELD_RESOURCE_NAME = "resourceName";

    // The keyed asset a LINKED find is part of, for the part-of filter.
    public static final String FIELD_PART_OF_ID = "partOfId";

    // The start of a source's last complete read, against which a find counts as missing.
    public static final String FIELD_LAST_SUCCEEDED_AT = "lastSucceededAt";

    // -------------------------------------------------------------------------
    // Column Lengths
    // -------------------------------------------------------------------------

    // Length of external_id; Azure resource ids can be long.
    public static final int EXTERNAL_ID_MAX_LENGTH = 1024;

    // Length of resource_name, the name the provider gives.
    public static final int RESOURCE_NAME_MAX_LENGTH = 255;

    // Length of resource_group.
    public static final int RESOURCE_GROUP_MAX_LENGTH = 255;

    // Length of region.
    public static final int REGION_MAX_LENGTH = 64;

    // Length of detail, the short provider facts a reviewer reads.
    public static final int DETAIL_MAX_LENGTH = 255;

    // -------------------------------------------------------------------------
    // External Ids
    // -------------------------------------------------------------------------

    // A subscription's external id, the way Azure writes the id of a subscription.
    public static final String AZURE_SUBSCRIPTION_EXTERNAL_ID_PREFIX = "/subscriptions/";

    // Joins the type and the external id of a find into one key while merging.
    public static final String MERGE_KEY_SEPARATOR = "|";

    // -------------------------------------------------------------------------
    // GitHub
    // -------------------------------------------------------------------------

    // GitHub's owner type of an organization account.
    public static final String GITHUB_OWNER_TYPE_ORGANIZATION = "Organization";

    // GitHub topics have no value, so each topic tag gets this empty one.
    public static final String GITHUB_TOPIC_TAG_VALUE = "";

    // -------------------------------------------------------------------------
    // Detail Texts
    // -------------------------------------------------------------------------

    // Detail of a private repository.
    public static final String DETAIL_PRIVATE = "private";

    // Detail of a public repository.
    public static final String DETAIL_PUBLIC = "public";

    // Added to the detail of an archived repository.
    public static final String DETAIL_ARCHIVED = "archived";

    // Joins the parts of a detail.
    public static final String DETAIL_SEPARATOR = " · ";

    // -------------------------------------------------------------------------
    // Locations Of New Finds
    // -------------------------------------------------------------------------

    // Location of a new Azure find, followed by its region when it has one.
    public static final String LOCATION_AZURE = "Azure";

    // Location of a new GitHub find.
    public static final String LOCATION_GITHUB = "GitHub";

    // Joins the provider and the region of a location.
    public static final String LOCATION_SEPARATOR = " ";

    // -------------------------------------------------------------------------
    // Sync State
    // -------------------------------------------------------------------------

    // A claim older than this is taken over: the sync that held it died without releasing it.
    public static final Duration CLAIM_STALE_AFTER = Duration.ofMinutes(15);

    // A manual sync is refused while every source it would run finished a run less than this long ago, so a loop of
    // sync requests cannot spend the provider quotas the scheduled syncs and other features share.
    public static final Duration MANUAL_SYNC_COOLDOWN = Duration.ofMinutes(5);

    // The last error stored for a failure that carries no error code of its own.
    public static final String ERROR_UNEXPECTED = "UNEXPECTED";

    // Length of last_error of a discovery source.
    public static final int LAST_ERROR_MAX_LENGTH = 255;

    // Unchanged finds marked as seen per statement, well below the bind parameter limit of PostgreSQL.
    public static final int SEEN_BATCH_SIZE = 1000;

    // -------------------------------------------------------------------------
    // Review
    // -------------------------------------------------------------------------

    // Most assets one review may change, so one request stays short.
    public static final int REVIEW_ASSET_IDS_MAX_SIZE = 200;

    // Length of review_note.
    public static final int REVIEW_NOTE_MAX_LENGTH = 1000;

    // Length of the owner role a review may set.
    public static final int OWNER_ROLE_MAX_LENGTH = 100;

    // Refuses a review without assets.
    public static final String REVIEW_ASSET_IDS_REQUIRED_MESSAGE = "Select at least one asset to review";

    // Refuses a review of more assets than one request may change.
    public static final String REVIEW_ASSET_IDS_SIZE_MESSAGE = "Review at most 200 assets at once";

    // Refuses a review item without an asset id.
    public static final String REVIEW_ASSET_ID_REQUIRED_MESSAGE = "Asset IDs must not be null";

    // Refuses a null entry in the list of assets to review.
    public static final String REVIEW_ASSET_REQUIRED_MESSAGE = "Assets to review must not be null";

    // Refuses a review without the status to set.
    public static final String REVIEW_STATUS_REQUIRED_MESSAGE = "Discovery status is required";

    // Refuses an owner role longer than its column.
    public static final String OWNER_ROLE_SIZE_MESSAGE = "Owner role must be at most 100 characters";

    // Refuses a review note longer than its column.
    public static final String REVIEW_NOTE_SIZE_MESSAGE = "Review note must be at most 1000 characters";

    // Refuses an external id filter longer than the column it matches.
    public static final String EXTERNAL_ID_FILTER_SIZE_MESSAGE = "External id filter must be at most "
            + EXTERNAL_ID_MAX_LENGTH + " characters";

    // -------------------------------------------------------------------------
    // Schedule
    // -------------------------------------------------------------------------

    // Property of the cron of the daily sync, with its default after the colon: 05:00, after the
    // 04:30 check of the Azure connections.
    public static final String SYNC_CRON_PROPERTY = "${scheduling.compliance-discovery.cron:0 0 5 * * *}";
}
