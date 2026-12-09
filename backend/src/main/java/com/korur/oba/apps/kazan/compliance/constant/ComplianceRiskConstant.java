package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the risks of an
 * organization and their links. The limits repeat the column lengths and check
 * constraints of kazan.compliance_risks, so a request that passes validation also fits
 * the database.
 *
 * Bigger picture:
 * Shared by the risk specification, sorts, request DTOs and error values of the
 * compliance domain, which keeps those classes free of string and number literals.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRiskConstant {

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
    private ComplianceRiskConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Primary key, matched by the subqueries of the link filters.
    public static final String FIELD_ID = "id";

    // Tenant column every risk query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KRSK-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Risk title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Free-text risk category, filtered by exact value.
    public static final String FIELD_CATEGORY = "category";

    // Role accountable for the risk, filtered by exact value.
    public static final String FIELD_OWNER_ROLE = "ownerRole";

    // Likelihood times impact, the default way to rank risks.
    public static final String FIELD_SCORE = "score";

    // Likelihood rating, offered as a sort.
    public static final String FIELD_LIKELIHOOD = "likelihood";

    // Impact rating, offered as a sort.
    public static final String FIELD_IMPACT = "impact";

    // Lifecycle status, filtered by exact value.
    public static final String FIELD_STATUS = "status";

    // Chosen treatment, filtered by exact value.
    public static final String FIELD_TREATMENT = "treatment";

    // Draft or approved, filtered by exact value.
    public static final String FIELD_APPROVAL = "approval";

    // Last change time, offered as a sort.
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // Day of the next review, for the overdue filter and offered as a sort.
    public static final String FIELD_NEXT_REVIEW_AT = "nextReviewAt";

    // Assets association of the risk, for the asset filter.
    public static final String FIELD_ASSETS = "assets";

    // Controls association of the risk, for the control and requirement filters.
    public static final String FIELD_CONTROLS = "controls";

    // Requirements association of a control, for the requirement filter that goes through the risk's controls.
    public static final String FIELD_REQUIREMENTS = "requirements";

    // Vulnerabilities association of the risk, for the vulnerability filter.
    public static final String FIELD_VULNERABILITIES = "vulnerabilities";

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

    // Names the risk ID of an error raised for a missing or foreign risk.
    public static final String FIELD_RISK_ID = "riskId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Names the control list of a risk update that holds an unknown or foreign control.
    public static final String FIELD_CONTROL_IDS = "controlIds";

    // Names the vulnerability list of a risk update that holds a foreign or deleted vulnerability.
    public static final String FIELD_VULNERABILITY_IDS = "vulnerabilityIds";

    // Names the review day of a review dated in the future.
    public static final String FIELD_REVIEWED_ON = "reviewedOn";

    // Names the reviewer list of a review that holds a user who is no active member of the organization.
    public static final String FIELD_REVIEWER_IDS = "reviewerIds";

    // The name of sortBy that sorts by number, since the text of a key puts KRSK-100 before KRSK-99.
    public static final String SORT_BY_KEY = FIELD_KEY;

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in control keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest risk title.
    public static final int TITLE_MAX_LENGTH = 255;

    // Longest category.
    public static final int CATEGORY_MAX_LENGTH = 100;

    // Longest owner role, a role name rather than a person so it survives staff changes.
    public static final int OWNER_ROLE_MAX_LENGTH = 100;

    // Longest description or treatment plan.
    public static final int TEXT_MAX_LENGTH = 20000;

    // Longest approvers text.
    public static final int APPROVED_BY_MAX_LENGTH = 255;

    // Longest justification for accepting a risk.
    public static final int ACCEPTANCE_JUSTIFICATION_MAX_LENGTH = 2000;

    // Lowest likelihood or impact on the five-point scale.
    public static final int MIN_RATING = 1;

    // Highest likelihood or impact on the five-point scale.
    public static final int MAX_RATING = 5;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // Most assets, controls or vulnerabilities in one replace of a risk's links.
    public static final int LINK_IDS_MAX_SIZE = 200;

    // Longest review note; the column uses the same limit.
    public static final int REVIEW_NOTE_MAX_LENGTH = 2000;

    // Most reviewers named in one review.
    public static final int REVIEWER_IDS_MAX_SIZE = 10;

    // Furthest the next review may lie after the review, in months, so a risk is reassessed at least every two years.
    public static final int NEXT_REVIEW_MAX_MONTHS = 24;

    // Joins the reviewers' names into the approvers text of a risk a review approves.
    public static final String APPROVERS_SEPARATOR = " and ";

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // A risk cannot be listed without a title.
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";

    // The title fits its column.
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";

    // The category fits its column.
    public static final String CATEGORY_SIZE_MESSAGE = "Category must not exceed " + CATEGORY_MAX_LENGTH + " characters";

    // The description fits its column.
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + TEXT_MAX_LENGTH + " characters";

    // The treatment plan fits its column.
    public static final String TREATMENT_PLAN_SIZE_MESSAGE = "Treatment plan must not exceed " + TEXT_MAX_LENGTH + " characters";

    // Every risk has an accountable owner role.
    public static final String OWNER_ROLE_REQUIRED_MESSAGE = "Owner role is required";

    // The owner role fits its column.
    public static final String OWNER_ROLE_SIZE_MESSAGE = "Owner role must not exceed " + OWNER_ROLE_MAX_LENGTH + " characters";

    // The likelihood stays on the five-point scale, as the column check does.
    public static final String LIKELIHOOD_RANGE_MESSAGE = "Likelihood must be between " + MIN_RATING + " and " + MAX_RATING;

    // The impact stays on the five-point scale, as the column check does.
    public static final String IMPACT_RANGE_MESSAGE = "Impact must be between " + MIN_RATING + " and " + MAX_RATING;

    // Every risk records how it is treated.
    public static final String TREATMENT_REQUIRED_MESSAGE = "Treatment is required";

    // Every risk has a lifecycle status.
    public static final String STATUS_REQUIRED_MESSAGE = "Status is required";

    // Every risk is either a draft or approved by its owner.
    public static final String APPROVAL_REQUIRED_MESSAGE = "Approval is required";

    // The approvers text fits its column.
    public static final String APPROVED_BY_SIZE_MESSAGE = "Approved by must not exceed " + APPROVED_BY_MAX_LENGTH + " characters";

    // The acceptance justification fits its column.
    public static final String ACCEPTANCE_JUSTIFICATION_SIZE_MESSAGE = "Acceptance justification must not exceed "
            + ACCEPTANCE_JUSTIFICATION_MAX_LENGTH + " characters";

    // A risk is always assessed against at least one asset.
    public static final String ASSET_IDS_REQUIRED_MESSAGE = "Asset IDs are required; a risk needs at least one asset";

    // Bounds the asset list of a risk between one and the link limit.
    public static final String ASSET_IDS_SIZE_MESSAGE = "A risk needs between 1 and " + LINK_IDS_MAX_SIZE + " assets";

    // A missing list would be ambiguous; an empty list is how every link is removed.
    public static final String LINK_IDS_REQUIRED_MESSAGE = "IDs are required; send an empty list to unlink all";

    // Bounds one link replace.
    public static final String LINK_IDS_SIZE_MESSAGE = "At most " + LINK_IDS_MAX_SIZE + " IDs";

    // A null entry would match no row.
    public static final String LINK_ID_REQUIRED_MESSAGE = "An ID must not be null";

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";

    // A review always records its day.
    public static final String REVIEWED_ON_REQUIRED_MESSAGE = "Reviewed on is required";

    // A review always records what the owners decided.
    public static final String REVIEW_OUTCOME_REQUIRED_MESSAGE = "Outcome is required";

    // A review always says what was discussed.
    public static final String REVIEW_NOTE_REQUIRED_MESSAGE = "Note is required";

    // The note fits its column.
    public static final String REVIEW_NOTE_SIZE_MESSAGE = "Note must not exceed " + REVIEW_NOTE_MAX_LENGTH
            + " characters";

    // Bounds the reviewers of one review.
    public static final String REVIEWER_IDS_SIZE_MESSAGE = "At most " + REVIEWER_IDS_MAX_SIZE + " reviewers";

    // Every review plans the next one.
    public static final String NEXT_REVIEW_AT_REQUIRED_MESSAGE = "Next review at is required";

    // The owner role filter cannot be longer than any owner role.
    public static final String OWNER_ROLE_FILTER_SIZE_MESSAGE = "Owner role filter must be at most " + OWNER_ROLE_MAX_LENGTH
            + " characters";
}
