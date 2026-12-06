package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Field names, limits and validation messages of the risks of an organization and
 * their links. The limits repeat the column lengths and check constraints of
 * kazan.compliance_risks.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRiskConstant {

    private ComplianceRiskConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Entity fields, for specifications and sorts ---

    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_NUMBER = "number";
    public static final String FIELD_KEY = "key";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_CATEGORY = "category";
    public static final String FIELD_OWNER_ROLE = "ownerRole";
    public static final String FIELD_SCORE = "score";
    public static final String FIELD_LIKELIHOOD = "likelihood";
    public static final String FIELD_IMPACT = "impact";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_TREATMENT = "treatment";
    public static final String FIELD_APPROVAL = "approval";
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // Many-to-many associations of the risk, for the filters on linked rows.
    public static final String FIELD_ASSETS = "assets";
    public static final String FIELD_REQUIREMENTS = "requirements";
    public static final String FIELD_VULNERABILITIES = "vulnerabilities";

    // LIKE pattern pieces of the search filter.
    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // --- Error values ---

    public static final String FIELD_VULNERABILITY_IDS = "vulnerabilityIds";
    public static final String FIELD_APPROVAL_VALUE = "approval";
    public static final String FIELD_TREATMENT_VALUE = "treatment";

    /**
     * The name of sortBy that sorts by number, since the text of a key puts KRSK-100
     * before KRSK-99.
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
    public static final int CATEGORY_MAX_LENGTH = 100;
    public static final int OWNER_ROLE_MAX_LENGTH = 100;
    public static final int TEXT_MAX_LENGTH = 20000;
    public static final int APPROVED_BY_MAX_LENGTH = 255;
    public static final int ACCEPTANCE_JUSTIFICATION_MAX_LENGTH = 2000;
    public static final int MIN_RATING = 1;
    public static final int MAX_RATING = 5;
    public static final int SEARCH_MAX_LENGTH = 255;

    /**
     * Most assets, requirements or vulnerabilities in one replace of a risk's links.
     */
    public static final int LINK_IDS_MAX_SIZE = 200;

    // --- Validation messages ---

    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";
    public static final String CATEGORY_SIZE_MESSAGE = "Category must not exceed " + CATEGORY_MAX_LENGTH + " characters";
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + TEXT_MAX_LENGTH + " characters";
    public static final String TREATMENT_PLAN_SIZE_MESSAGE = "Treatment plan must not exceed " + TEXT_MAX_LENGTH + " characters";
    public static final String OWNER_ROLE_REQUIRED_MESSAGE = "Owner role is required";
    public static final String OWNER_ROLE_SIZE_MESSAGE = "Owner role must not exceed " + OWNER_ROLE_MAX_LENGTH + " characters";
    public static final String LIKELIHOOD_REQUIRED_MESSAGE = "Likelihood is required";
    public static final String LIKELIHOOD_RANGE_MESSAGE = "Likelihood must be between " + MIN_RATING + " and " + MAX_RATING;
    public static final String IMPACT_REQUIRED_MESSAGE = "Impact is required";
    public static final String IMPACT_RANGE_MESSAGE = "Impact must be between " + MIN_RATING + " and " + MAX_RATING;
    public static final String TREATMENT_REQUIRED_MESSAGE = "Treatment is required";
    public static final String STATUS_REQUIRED_MESSAGE = "Status is required";
    public static final String APPROVAL_REQUIRED_MESSAGE = "Approval is required";
    public static final String APPROVED_BY_SIZE_MESSAGE = "Approved by must not exceed " + APPROVED_BY_MAX_LENGTH + " characters";
    public static final String ACCEPTANCE_JUSTIFICATION_SIZE_MESSAGE = "Acceptance justification must not exceed "
            + ACCEPTANCE_JUSTIFICATION_MAX_LENGTH + " characters";
    public static final String ASSET_IDS_REQUIRED_MESSAGE = "Asset IDs are required; a risk needs at least one asset";
    public static final String ASSET_IDS_SIZE_MESSAGE = "A risk needs between 1 and " + LINK_IDS_MAX_SIZE + " assets";
    public static final String LINK_IDS_REQUIRED_MESSAGE = "IDs are required; send an empty list to unlink all";
    public static final String LINK_IDS_SIZE_MESSAGE = "At most " + LINK_IDS_MAX_SIZE + " IDs";
    public static final String LINK_ID_REQUIRED_MESSAGE = "An ID must not be null";
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";
    public static final String OWNER_ROLE_FILTER_SIZE_MESSAGE = "Owner role filter must be at most " + OWNER_ROLE_MAX_LENGTH
            + " characters";
}
