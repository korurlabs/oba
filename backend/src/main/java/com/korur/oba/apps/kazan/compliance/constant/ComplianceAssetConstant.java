package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Field names, limits and validation messages of the assets of an organization.
 * The limits repeat the column lengths and check constraints of kazan.compliance_assets.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceAssetConstant {

    private ComplianceAssetConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Entity fields, for specifications and sorts ---

    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_NUMBER = "number";
    public static final String FIELD_KEY = "key";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_CATEGORY = "category";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // LIKE pattern pieces of the search filter.
    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // --- Error values ---

    public static final String FIELD_ASSET_ID = "assetId";
    public static final String FIELD_ASSET_IDS = "assetIds";
    public static final String FIELD_RISK_KEYS = "riskKeys";

    /**
     * The name of sortBy that sorts by number, since the text of a key puts BM-100
     * before BM-99.
     */
    public static final String SORT_BY_KEY = FIELD_KEY;

    // --- Limits ---

    /**
     * Format of a key: the prefix in force at creation, a hyphen and the number with
     * at least two digits, as in control keys.
     */
    public static final String KEY_FORMAT = "%s-%02d";

    public static final int KEY_MAX_LENGTH = 32;
    public static final int NAME_MAX_LENGTH = 255;
    public static final int OWNER_ROLE_MAX_LENGTH = 100;
    public static final int LOCATION_MAX_LENGTH = 500;
    public static final int DESCRIPTION_MAX_LENGTH = 20000;
    public static final int RETIREMENT_REASON_MAX_LENGTH = 2000;
    public static final int SEARCH_MAX_LENGTH = 255;

    /**
     * Most assets in one replace of a control's asset links.
     */
    public static final int ASSET_IDS_MAX_SIZE = 200;

    // --- Validation messages ---

    public static final String NAME_REQUIRED_MESSAGE = "Name is required";
    public static final String NAME_SIZE_MESSAGE = "Name must not exceed " + NAME_MAX_LENGTH + " characters";
    public static final String CATEGORY_REQUIRED_MESSAGE = "Category is required";
    public static final String OWNER_ROLE_REQUIRED_MESSAGE = "Owner role is required";
    public static final String OWNER_ROLE_SIZE_MESSAGE = "Owner role must not exceed " + OWNER_ROLE_MAX_LENGTH + " characters";
    public static final String LOCATION_SIZE_MESSAGE = "Location must not exceed " + LOCATION_MAX_LENGTH + " characters";
    public static final String CONFIDENTIALITY_REQUIRED_MESSAGE = "Confidentiality is required";
    public static final String INTEGRITY_REQUIRED_MESSAGE = "Integrity is required";
    public static final String AVAILABILITY_REQUIRED_MESSAGE = "Availability is required";
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + DESCRIPTION_MAX_LENGTH + " characters";
    public static final String STATUS_REQUIRED_MESSAGE = "Status is required";
    public static final String RETIREMENT_REASON_SIZE_MESSAGE = "Retirement reason must not exceed " + RETIREMENT_REASON_MAX_LENGTH + " characters";
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";
    public static final String ASSET_IDS_REQUIRED_MESSAGE = "Asset IDs are required; send an empty list to "
            + "unlink every asset";
    public static final String ASSET_IDS_SIZE_MESSAGE = "At most " + ASSET_IDS_MAX_SIZE + " asset IDs";
    public static final String ASSET_ID_REQUIRED_MESSAGE = "An asset ID must not be null";
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";
}
