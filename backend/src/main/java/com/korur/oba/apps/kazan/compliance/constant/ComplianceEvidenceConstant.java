package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the evidence of an
 * organization. The limits repeat the column lengths and check constraints of
 * kazan.compliance_evidence, so a request that passes validation also fits the database.
 *
 * Bigger picture:
 * Shared by the evidence specification, sorts and request DTOs of the compliance
 * domain, which keeps those classes free of string and number literals. Final with a
 * private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceConstant {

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
    private ComplianceEvidenceConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Primary key, matched by the control filter's subquery.
    public static final String FIELD_ID = "id";

    // Tenant column every evidence query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KEVD-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Evidence title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Evidence type, filtered by exact value.
    public static final String FIELD_TYPE = "type";

    // Collection date, offered as a sort.
    public static final String FIELD_COLLECTED_AT = "collectedAt";

    // End of validity, offered as a sort so expiring evidence can be found.
    public static final String FIELD_VALID_UNTIL = "validUntil";

    // Last change time, offered as a sort.
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // Many-to-many association of the evidence, for the control filter.
    public static final String FIELD_CONTROLS = "controls";

    // -------------------------------------------------------------------------
    // Error Values
    // -------------------------------------------------------------------------

    // Names the evidence ID of an error raised for a missing or foreign evidence item.
    public static final String FIELD_EVIDENCE_ID = "evidenceId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Names the control list of a link replace that holds a foreign or deleted control.
    public static final String FIELD_CONTROL_IDS = "controlIds";

    // Names the control a drill ticket exercises that its drill evidence leaves out.
    public static final String FIELD_CONTROL_ID = "controlId";

    // Names the source ID that does not exist in the organization or does not fit the evidence type.
    public static final String FIELD_SOURCE_ID = "sourceId";

    // -------------------------------------------------------------------------
    // Search
    // -------------------------------------------------------------------------

    // Wildcard that makes the search match anywhere in the text.
    public static final String LIKE_WILDCARD = "%";

    // Escape character, so a percent or underscore typed by the user matches itself.
    public static final char LIKE_ESCAPE = '\\';

    // Characters that LIKE would read as wildcards or escapes.
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    // Replacement that puts the escape character in front of each special character.
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // The name of sortBy that sorts by number, since the text of a key puts KEVD-100 before KEVD-99.
    public static final String SORT_BY_KEY = FIELD_KEY;

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in control keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest evidence title.
    public static final int TITLE_MAX_LENGTH = 255;

    // Longest description.
    public static final int DESCRIPTION_MAX_LENGTH = 20000;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // Most controls in one replace of an evidence item's links.
    public static final int CONTROL_IDS_MAX_SIZE = 200;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // Evidence cannot be listed without a title.
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";

    // The title fits its column.
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";

    // The description fits its column.
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + DESCRIPTION_MAX_LENGTH + " characters";

    // The type decides which source the evidence points at.
    public static final String TYPE_REQUIRED_MESSAGE = "Type is required";

    // An auditor needs to know when the evidence was collected.
    public static final String COLLECTED_AT_REQUIRED_MESSAGE = "Collection date is required";

    // A missing list would be ambiguous; an empty list is how every link is removed.
    public static final String CONTROL_IDS_REQUIRED_MESSAGE = "Control IDs are required; send an empty list to "
            + "unlink every control";

    // Bounds one link replace.
    public static final String CONTROL_IDS_SIZE_MESSAGE = "At most " + CONTROL_IDS_MAX_SIZE + " control IDs";

    // A null entry would match no control.
    public static final String CONTROL_ID_REQUIRED_MESSAGE = "A control ID must not be null";

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH + " characters";
}
