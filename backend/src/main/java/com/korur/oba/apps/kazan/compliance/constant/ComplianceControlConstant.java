package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits, search tokens and validation messages of compliance
 * controls. The limits repeat the column lengths and check constraints of
 * kazan.compliance_controls, so a request that passes validation also fits the table.
 *
 * Bigger picture:
 * Shared by the control requests, the control list query, the specification, the
 * validator and the services, which keeps them free of string and number literals.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public final class ComplianceControlConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     */
    private ComplianceControlConstant() {
    }

    // -------------------------------------------------------------------------
    // Field Names
    // -------------------------------------------------------------------------

    // Key of the control ID in the error values of a refused control write.
    public static final String FIELD_CONTROL_ID = "controlId";

    // Entity field of the control name, also the key of the name in the error values of a duplicate.
    public static final String FIELD_NAME = "name";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Entity field the list query filters on, so one organization never sees another's controls.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Entity field of the control key such as KCTL-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Entity field of the workflow status, a filter of the list query.
    public static final String FIELD_STATUS = "status";

    // Entity field of the category, the first part of the default list sort.
    public static final String FIELD_CATEGORY = "category";

    // Entity field of the number within the organization, the second part of the default list sort.
    public static final String FIELD_NUMBER = "number";

    // -------------------------------------------------------------------------
    // Keys And Limits
    // -------------------------------------------------------------------------

    // Longest control key; the key column has the same length.
    public static final int KEY_MAX_LENGTH = 32;

    // Validation message of a key filter longer than a key can be.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most 32 characters";

    // Shape of a key: the prefix, a hyphen and the number with at least two digits, so KCTL-01 and KCTL-100.
    public static final String KEY_FORMAT = "%s-%02d";

    // Unique constraint on organization and name that catches a duplicate name from a concurrent write.
    public static final String NAME_UNIQUE_CONSTRAINT = "compliance_controls_organization_id_name_uk";

    // Longest control name; the name column has the same length.
    public static final int NAME_MAX_LENGTH = 255;

    // Longest description and expected state; the text columns have the same length.
    public static final int TEXT_MAX_LENGTH = 5000;

    // Lowest weight of a control in the score.
    public static final int MIN_WEIGHT = 1;

    // Highest weight of a control in the score.
    public static final int MAX_WEIGHT = 100;

    // Longest search text; nothing longer than a name can match one.
    public static final int SEARCH_MAX_LENGTH = 255;

    // -------------------------------------------------------------------------
    // Search
    // -------------------------------------------------------------------------

    // SQL LIKE wildcard put around the search text, so it matches anywhere in the name.
    public static final String LIKE_WILDCARD = "%";

    // Escape character of the LIKE pattern, so a typed % or _ is matched as itself.
    public static final char LIKE_ESCAPE = '\\';

    // The characters that have a meaning in a LIKE pattern and must be escaped in the search text.
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    // Replacement that puts the escape character in front of each special character.
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // Shown when a control request has no name.
    public static final String NAME_REQUIRED_MESSAGE = "Name is required";

    // Shown when a control name is longer than the column allows.
    public static final String NAME_SIZE_MESSAGE = "Name must not exceed 255 characters";

    // Shown when a description is longer than the column allows.
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed 5000 characters";

    // Shown when a control request has no expected state.
    public static final String EXPECTED_REQUIRED_MESSAGE = "Expected state is required";

    // Shown when an expected state is longer than the column allows.
    public static final String EXPECTED_SIZE_MESSAGE = "Expected state must not exceed 5000 characters";

    // Shown when a control request has no weight.
    public static final String WEIGHT_REQUIRED_MESSAGE = "Weight is required";

    // Shown when a weight is outside 1 to 100.
    public static final String WEIGHT_RANGE_MESSAGE = "Weight must be between 1 and 100";

    // Shown when an outcome request has no outcome.
    public static final String OUTCOME_REQUIRED_MESSAGE = "Outcome is required";

    // Shown when a status request has no status.
    public static final String STATUS_REQUIRED_MESSAGE = "Status is required";

    // Shown when a search text is longer than a name can be.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed 255 characters";
}
