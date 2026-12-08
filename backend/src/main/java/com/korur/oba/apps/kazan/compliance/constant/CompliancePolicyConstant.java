package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the policies of an
 * organization and their control links. The limits repeat the column lengths and check
 * constraints of kazan.compliance_policies, so a request that passes validation also fits
 * the database.
 *
 * Bigger picture:
 * Shared by the policy specification, sorts, request DTOs, validator and error values of
 * the compliance domain, which keeps those classes free of string and number literals.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePolicyConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private CompliancePolicyConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Primary key, matched by the subquery of the control filter.
    public static final String FIELD_ID = "id";

    // Tenant column every policy query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KPOL-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Policy title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Role accountable for the policy, filtered by exact value.
    public static final String FIELD_OWNER_ROLE = "ownerRole";

    // Lifecycle status, filtered by exact value.
    public static final String FIELD_STATUS = "status";

    // Review interval in months, offered as a sort.
    public static final String FIELD_REVIEW_INTERVAL_MONTHS = "reviewIntervalMonths";

    // Day of the last review, offered as a sort.
    public static final String FIELD_LAST_REVIEWED_ON = "lastReviewedOn";

    // Day the next review is due, used by the review-due filter and offered as a sort.
    public static final String FIELD_NEXT_REVIEW_ON = "nextReviewOn";

    // Last change time, offered as a sort.
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // Controls association of the policy, for the control filter.
    public static final String FIELD_CONTROLS = "controls";

    // Wildcard that makes the search match anywhere in the text.
    public static final String LIKE_WILDCARD = "%";

    // Escape character, so a percent or underscore typed by the user matches itself.
    public static final char LIKE_ESCAPE = '\\';

    // Characters that LIKE would read as wildcards or escapes.
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    // Replacement that puts the escape character in front of each special character.
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // The name of sortBy that sorts by number, since the text of a key puts KPOL-100 before KPOL-99.
    public static final String SORT_BY_KEY = FIELD_KEY;

    // -------------------------------------------------------------------------
    // Error Values
    // -------------------------------------------------------------------------

    // Names the policy ID of an error raised for a missing or foreign policy.
    public static final String FIELD_POLICY_ID = "policyId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Names the control list of a policy write that holds an ID that is no control of the organization.
    public static final String FIELD_CONTROL_IDS = "controlIds";

    // Names the review interval of a policy write outside the allowed months.
    public static final String FIELD_REVIEW_INTERVAL = "reviewIntervalMonths";

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in risk keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest policy title.
    public static final int TITLE_MAX_LENGTH = 255;

    // Longest owner role, a role name rather than a person so it survives staff changes.
    public static final int OWNER_ROLE_MAX_LENGTH = 100;

    // Longest policy text in characters; the column check uses the same limit.
    public static final int BODY_MAX_LENGTH = 100000;

    // Longest retirement reason.
    public static final int RETIRED_REASON_MAX_LENGTH = 2000;

    // Shortest review interval in months; the column check uses the same bound.
    public static final int MIN_REVIEW_INTERVAL_MONTHS = 1;

    // Longest review interval in months, three years; the column check uses the same bound.
    public static final int MAX_REVIEW_INTERVAL_MONTHS = 36;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // Most controls in one write of a policy's links.
    public static final int CONTROL_IDS_MAX_SIZE = 200;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";

    // The owner role filter cannot be longer than any owner role.
    public static final String OWNER_ROLE_FILTER_SIZE_MESSAGE = "Owner role filter must be at most "
            + OWNER_ROLE_MAX_LENGTH + " characters";

    // A policy without a title cannot be found in the register.
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";

    // The title fits its column.
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";

    // Every policy has a role that answers for it.
    public static final String OWNER_ROLE_REQUIRED_MESSAGE = "Owner role is required";

    // The owner role fits its column.
    public static final String OWNER_ROLE_SIZE_MESSAGE = "Owner role must not exceed " + OWNER_ROLE_MAX_LENGTH
            + " characters";

    // A policy is its text, so an empty one commits the organization to nothing.
    public static final String BODY_REQUIRED_MESSAGE = "Policy text is required";

    // The text stays within the column check.
    public static final String BODY_SIZE_MESSAGE = "Policy text must not exceed " + BODY_MAX_LENGTH + " characters";

    // The review interval stays within the column check.
    public static final String REVIEW_INTERVAL_RANGE_MESSAGE = "Review interval must be between "
            + MIN_REVIEW_INTERVAL_MONTHS + " and " + MAX_REVIEW_INTERVAL_MONTHS + " months";

    // The control list is a full replace, so a missing list would be ambiguous.
    public static final String CONTROL_IDS_REQUIRED_MESSAGE = "Control IDs are required; send an empty list to "
            + "unlink all";

    // One write links a bounded number of controls.
    public static final String CONTROL_IDS_SIZE_MESSAGE = "At most " + CONTROL_IDS_MAX_SIZE + " controls";

    // A null entry in the control list names no control.
    public static final String CONTROL_ID_REQUIRED_MESSAGE = "A control ID must not be null";

    // A retired policy records why it was withdrawn.
    public static final String RETIRED_REASON_REQUIRED_MESSAGE = "Reason is required";

    // The reason fits its column.
    public static final String RETIRED_REASON_SIZE_MESSAGE = "Reason must not exceed " + RETIRED_REASON_MAX_LENGTH
            + " characters";
}
