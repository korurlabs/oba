package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits, search tokens and validation messages of compliance
 * frameworks, their requirements, the applicability of a requirement and the links of
 * controls to requirements. The limits repeat the column lengths of the kazan tables,
 * so a request that passes validation also fits the database.
 *
 * Bigger picture:
 * Shared by the specifications, sorts, request DTOs, validators and the readiness
 * calculator of the compliance domain, which keeps those classes free of string and
 * number literals. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceFrameworkConstant {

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
    private ComplianceFrameworkConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Unique key of a framework or a requirement, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Framework name, shown in the framework list and matched by search.
    public static final String FIELD_NAME = "name";

    // Requirement code such as A.5.1, the default sort of the requirement list.
    public static final String FIELD_CODE = "code";

    // Requirement title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Framework or requirement description, matched by search.
    public static final String FIELD_DESCRIPTION = "description";

    // Framework ID column of a requirement, matched by the framework key filter.
    public static final String FIELD_FRAMEWORK_ID = "frameworkId";

    // First default sort of the requirement list. A requirement holds only its framework ID, so the database groups
    // the rows by that ID and the requirement query service puts the groups in framework key order.
    public static final String FIELD_FRAMEWORK_KEY = FIELD_FRAMEWORK_ID;

    // Tenant column of the applicability rows, so one organization never sees another's decisions.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Requirement ID column of an applicability row, matched by the applicable filter, and named in error values
    // of the applicability write.
    public static final String FIELD_REQUIREMENT_ID = "requirementId";

    // Applicability flag of an organization's decision on a requirement.
    public static final String FIELD_APPLICABLE = "applicable";

    // -------------------------------------------------------------------------
    // Error Values
    // -------------------------------------------------------------------------

    // Error value key naming the framework key a request referred to.
    public static final String FIELD_FRAMEWORK_KEY_VALUE = "frameworkKey";

    // Error value key naming the requirement IDs that are not in the framework.
    public static final String FIELD_REQUIREMENT_IDS = "requirementIds";

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Longest framework key; the column uses the same limit.
    public static final int FRAMEWORK_KEY_MAX_LENGTH = 32;

    // Longest requirement key; the column uses the same limit.
    public static final int REQUIREMENT_KEY_MAX_LENGTH = 64;

    // Longest justification; the column uses the same limit.
    public static final int JUSTIFICATION_MAX_LENGTH = 2000;

    // Most requirement IDs in one replace of a control's links, to bound the request size.
    public static final int REQUIREMENT_IDS_MAX_SIZE = 200;

    // Longest search text; nothing longer than a title can match one.
    public static final int SEARCH_MAX_LENGTH = 255;

    // -------------------------------------------------------------------------
    // Search
    // -------------------------------------------------------------------------

    // Wildcard wrapped around search text for a contains match.
    public static final String LIKE_WILDCARD = "%";

    // Escape character declared on the LIKE, so user input cannot act as a wildcard.
    public static final char LIKE_ESCAPE = '\\';

    // Characters that LIKE treats as special and that are escaped in search text.
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    // Replacement that puts the escape character before each special character.
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // -------------------------------------------------------------------------
    // Readiness
    // -------------------------------------------------------------------------

    // Readiness is a whole percentage.
    public static final int PERCENT = 100;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // Shown when the requirement key filter is longer than the column.
    public static final String REQUIREMENT_KEY_SIZE_MESSAGE = "Key filter must be at most 64 characters";

    // Shown when a framework key is longer than the column.
    public static final String FRAMEWORK_KEY_SIZE_MESSAGE = "Framework key must be at most 32 characters";

    // Shown when a link replace names no framework, which scopes the replace.
    public static final String FRAMEWORK_KEY_REQUIRED_MESSAGE = "Framework key is required";

    // Shown when search text is longer than any title it could match.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed 255 characters";

    // Shown when an applicability write leaves out the decision itself.
    public static final String APPLICABLE_REQUIRED_MESSAGE = "Applicable is required";

    // Shown when a justification is longer than the column.
    public static final String JUSTIFICATION_SIZE_MESSAGE = "Justification must not exceed 2000 characters";

    // Shown when a link replace sends no list; an empty list is the explicit way to unlink all.
    public static final String REQUIREMENT_IDS_REQUIRED_MESSAGE = "Requirement IDs are required; send an empty list "
            + "to unlink every requirement of the framework";

    // Shown when a link replace sends more IDs than the limit.
    public static final String REQUIREMENT_IDS_SIZE_MESSAGE = "At most 200 requirement IDs";

    // Shown when a link replace contains a null ID.
    public static final String REQUIREMENT_ID_REQUIRED_MESSAGE = "A requirement ID must not be null";
}
