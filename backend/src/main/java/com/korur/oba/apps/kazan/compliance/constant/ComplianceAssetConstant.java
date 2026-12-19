package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the assets of an
 * organization. The limits repeat the column lengths and check constraints of
 * kazan.compliance_assets, so a request that passes validation also fits the database.
 *
 * Bigger picture:
 * Shared by the asset specification, sorts, request DTOs and error values of the
 * compliance domain, which keeps those classes free of string and number literals.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceAssetConstant {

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
     * @updated 2026-12-06
     */
    private ComplianceAssetConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Tenant column every asset query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KAST-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Asset name, matched by search and offered as a sort.
    public static final String FIELD_NAME = "name";

    // Asset category, filtered by exact value.
    public static final String FIELD_CATEGORY = "category";

    // Active or retired, filtered by exact value.
    public static final String FIELD_STATUS = "status";

    // Last change time, offered as a sort.
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // Wildcard that makes the search match anywhere in the text.
    public static final String LIKE_WILDCARD = "%";

    // Escape character, so a percent or underscore typed by the user matches itself.
    public static final char LIKE_ESCAPE = '\\';

    // Characters that LIKE would read as wildcards or escapes.
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    // Replacement that puts the escape character in front of each special character.
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // -------------------------------------------------------------------------
    // Error Values
    // -------------------------------------------------------------------------

    // Names the asset that was not found or could not be deleted.
    public static final String FIELD_ASSET_ID = "assetId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Names the asset list of a link replace or a review that holds an asset it may not name.
    public static final String FIELD_ASSET_IDS = "assetIds";

    // Lists the keys of the risks that keep an asset from being deleted.
    public static final String FIELD_RISK_KEYS = "riskKeys";

    // Error value: the names of the backup sources that still read an asset, so the admin knows what to remove.
    public static final String FIELD_BACKUP_SOURCE_NAMES = "backupSourceNames";

    // Names the parent a LINKED review refused.
    public static final String FIELD_PART_OF_ASSET_ID = "partOfAssetId";

    // Member accountable for the asset; the errorValues key of an owner refusal.
    public static final String FIELD_OWNER_ID = "ownerId";

    // Otak supplier that provides the asset; the errorValues key of a supplier refusal.
    public static final String FIELD_SUPPLIER_ID = "supplierId";

    // The name of sortBy that sorts by number, since the text of a key puts KAST-100 before KAST-99.
    public static final String SORT_BY_KEY = FIELD_KEY;

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in control keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest asset name.
    public static final int NAME_MAX_LENGTH = 255;

    // Longest location text.
    public static final int LOCATION_MAX_LENGTH = 500;

    // Longest description.
    public static final int DESCRIPTION_MAX_LENGTH = 20000;

    // Longest reason for retiring an asset.
    public static final int RETIREMENT_REASON_MAX_LENGTH = 2000;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // Most assets in one replace of a control's asset links.
    public static final int ASSET_IDS_MAX_SIZE = 200;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // An asset cannot be listed without a name.
    public static final String NAME_REQUIRED_MESSAGE = "Name is required";

    // The name fits its column.
    public static final String NAME_SIZE_MESSAGE = "Name must not exceed " + NAME_MAX_LENGTH + " characters";

    // Every asset belongs to one category of the register.
    public static final String CATEGORY_REQUIRED_MESSAGE = "Category is required";

    // Every asset has an accountable owner, a member of the organization.
    public static final String OWNER_ID_REQUIRED_MESSAGE = "Owner id is required";

    // The location fits its column.
    public static final String LOCATION_SIZE_MESSAGE = "Location must not exceed " + LOCATION_MAX_LENGTH + " characters";

    // Confidentiality is one of the three ratings the criticality is derived from.
    public static final String CONFIDENTIALITY_REQUIRED_MESSAGE = "Confidentiality is required";

    // Integrity is one of the three ratings the criticality is derived from.
    public static final String INTEGRITY_REQUIRED_MESSAGE = "Integrity is required";

    // Availability is one of the three ratings the criticality is derived from.
    public static final String AVAILABILITY_REQUIRED_MESSAGE = "Availability is required";

    // The description fits its column.
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + DESCRIPTION_MAX_LENGTH + " characters";

    // Every asset is either active or retired.
    public static final String STATUS_REQUIRED_MESSAGE = "Status is required";

    // The retirement reason fits its column.
    public static final String RETIREMENT_REASON_SIZE_MESSAGE = "Retirement reason must not exceed " + RETIREMENT_REASON_MAX_LENGTH + " characters";

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // A missing list would be ambiguous; an empty list is how every link is removed.
    public static final String ASSET_IDS_REQUIRED_MESSAGE = "Asset IDs are required; send an empty list to "
            + "unlink every asset";

    // Bounds one link replace.
    public static final String ASSET_IDS_SIZE_MESSAGE = "At most " + ASSET_IDS_MAX_SIZE + " asset IDs";

    // A null entry would match no asset.
    public static final String ASSET_ID_REQUIRED_MESSAGE = "An asset ID must not be null";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";
}
