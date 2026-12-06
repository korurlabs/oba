package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Field names, limits and validation messages of the compliance score controls.
 * The limits repeat the column lengths and check constraints of kazan.compliance_controls.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceControlConstant {

    private ComplianceControlConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Field name constant for the control ID.
     */
    public static final String FIELD_CONTROL_ID = "controlId";

    /**
     * Field name constant for the control name.
     */
    public static final String FIELD_NAME = "name";

    /**
     * Field name constant for the stored control version in the error values of a refused write.
     */
    public static final String FIELD_VERSION = "version";

    /**
     * Field name constants of the list query: its filters and its sort.
     */
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_KEY = "key";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_CATEGORY = "category";
    public static final String FIELD_NUMBER = "number";

    /**
     * Longest key; the column uses the same limit.
     */
    public static final int KEY_MAX_LENGTH = 32;

    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most 32 characters";

    /**
     * Format of a key: the prefix in force at creation, a hyphen and the number
     * with at least two digits, as in vulnerability keys, so the first key is
     * KCTL-01 and the hundredth KCTL-100.
     */
    public static final String KEY_FORMAT = "%s-%02d";

    /**
     * Unique constraint on organization and name, which backs the name check
     * against a concurrent write.
     */
    public static final String NAME_UNIQUE_CONSTRAINT = "compliance_controls_organization_id_name_uk";

    /**
     * Longest control name.
     */
    public static final int NAME_MAX_LENGTH = 255;

    /**
     * Longest description and expected state.
     */
    public static final int TEXT_MAX_LENGTH = 5000;

    /**
     * Lowest weight of a control.
     */
    public static final int MIN_WEIGHT = 1;

    /**
     * Highest weight of a control.
     */
    public static final int MAX_WEIGHT = 100;

    /**
     * Longest search text; nothing longer than a name can match one.
     */
    public static final int SEARCH_MAX_LENGTH = 255;

    // --- Search ---

    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // --- Validation messages ---

    public static final String NAME_REQUIRED_MESSAGE = "Name is required";
    public static final String NAME_SIZE_MESSAGE = "Name must not exceed 255 characters";
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed 5000 characters";
    public static final String EXPECTED_REQUIRED_MESSAGE = "Expected state is required";
    public static final String EXPECTED_SIZE_MESSAGE = "Expected state must not exceed 5000 characters";
    public static final String WEIGHT_REQUIRED_MESSAGE = "Weight is required";
    public static final String WEIGHT_RANGE_MESSAGE = "Weight must be between 1 and 100";
    public static final String OUTCOME_REQUIRED_MESSAGE = "Outcome is required";
    public static final String STATUS_REQUIRED_MESSAGE = "Status is required";

    /**
     * Validation message of a write that names no control version.
     */
    public static final String VERSION_REQUIRED_MESSAGE = "Version is required";
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed 255 characters";
}
