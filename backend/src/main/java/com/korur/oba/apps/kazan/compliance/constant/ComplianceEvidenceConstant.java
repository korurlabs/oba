package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Field names, limits and validation messages of the evidence of an organization.
 * The limits repeat the column lengths and check constraints of
 * kazan.compliance_evidence.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceEvidenceConstant {

    private ComplianceEvidenceConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Entity fields, for specifications and sorts ---

    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_NUMBER = "number";
    public static final String FIELD_KEY = "key";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_TYPE = "type";
    public static final String FIELD_COLLECTED_AT = "collectedAt";
    public static final String FIELD_VALID_UNTIL = "validUntil";
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // Many-to-many association of the evidence, for the control filter.
    public static final String FIELD_CONTROLS = "controls";

    // --- Error values ---

    public static final String FIELD_EVIDENCE_ID = "evidenceId";
    public static final String FIELD_CONTROL_IDS = "controlIds";
    public static final String FIELD_SOURCE_ID = "sourceId";

    // LIKE pattern pieces of the search filter.
    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    /**
     * The name of sortBy that sorts by number, since the text of a key puts BW-100
     * before BW-99.
     */
    public static final String SORT_BY_KEY = FIELD_KEY;

    // --- Limits ---

    /**
     * Format of a key: the prefix in force at creation, a hyphen and the number with
     * at least two digits, as in control keys.
     */
    public static final String KEY_FORMAT = "%s-%02d";

    public static final int KEY_MAX_LENGTH = 32;
    public static final int TITLE_MAX_LENGTH = 255;
    public static final int DESCRIPTION_MAX_LENGTH = 20000;
    public static final int SEARCH_MAX_LENGTH = 255;

    /**
     * Most controls in one replace of an evidence item's links.
     */
    public static final int CONTROL_IDS_MAX_SIZE = 200;

    // --- Validation messages ---

    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + DESCRIPTION_MAX_LENGTH + " characters";
    public static final String TYPE_REQUIRED_MESSAGE = "Type is required";
    public static final String COLLECTED_AT_REQUIRED_MESSAGE = "Collection date is required";
    public static final String CONTROL_IDS_REQUIRED_MESSAGE = "Control IDs are required; send an empty list to "
            + "unlink every control";
    public static final String CONTROL_IDS_SIZE_MESSAGE = "At most " + CONTROL_IDS_MAX_SIZE + " control IDs";
    public static final String CONTROL_ID_REQUIRED_MESSAGE = "A control ID must not be null";
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";
}
