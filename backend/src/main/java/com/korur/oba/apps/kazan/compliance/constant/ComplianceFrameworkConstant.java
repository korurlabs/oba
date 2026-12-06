package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Field names, limits and validation messages of compliance frameworks, their
 * requirements, the applicability of a requirement and the links of controls to
 * requirements. The limits repeat the column lengths of the kazan tables.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceFrameworkConstant {

    private ComplianceFrameworkConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Entity fields, for specifications and sorts ---

    public static final String FIELD_KEY = "key";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_CODE = "code";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_DESCRIPTION = "description";
    public static final String FIELD_SORT_ORDER = "sortOrder";
    public static final String FIELD_FRAMEWORK = "framework";
    public static final String FIELD_FRAMEWORK_KEY = "framework.key";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_REQUIREMENT = "requirement";
    public static final String FIELD_REQUIREMENT_ID = "requirementId";
    public static final String FIELD_APPLICABLE = "applicable";

    // --- Error values ---

    public static final String FIELD_FRAMEWORK_KEY_VALUE = "frameworkKey";
    public static final String FIELD_REQUIREMENT_IDS = "requirementIds";

    // --- Limits ---

    /**
     * Longest framework key; the column uses the same limit.
     */
    public static final int FRAMEWORK_KEY_MAX_LENGTH = 32;

    /**
     * Longest requirement key; the column uses the same limit.
     */
    public static final int REQUIREMENT_KEY_MAX_LENGTH = 64;

    /**
     * Longest justification; the column uses the same limit.
     */
    public static final int JUSTIFICATION_MAX_LENGTH = 2000;

    /**
     * Most requirement IDs in one replace of a control's links.
     */
    public static final int REQUIREMENT_IDS_MAX_SIZE = 200;

    /**
     * Longest search text; nothing longer than a title can match one.
     */
    public static final int SEARCH_MAX_LENGTH = 255;

    // --- Search ---

    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // --- Readiness ---

    /**
     * Readiness is a whole percentage.
     */
    public static final int PERCENT = 100;

    // --- Validation messages ---

    public static final String REQUIREMENT_KEY_SIZE_MESSAGE = "Key filter must be at most 64 characters";
    public static final String FRAMEWORK_KEY_SIZE_MESSAGE = "Framework key must be at most 32 characters";
    public static final String FRAMEWORK_KEY_REQUIRED_MESSAGE = "Framework key is required";
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed 255 characters";
    public static final String APPLICABLE_REQUIRED_MESSAGE = "Applicable is required";
    public static final String JUSTIFICATION_SIZE_MESSAGE = "Justification must not exceed 2000 characters";
    public static final String REQUIREMENT_IDS_REQUIRED_MESSAGE = "Requirement IDs are required; send an empty list "
            + "to unlink every requirement of the framework";
    public static final String REQUIREMENT_IDS_SIZE_MESSAGE = "At most 200 requirement IDs";
    public static final String REQUIREMENT_ID_REQUIRED_MESSAGE = "A requirement ID must not be null";
}
