package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the drills of an organization and their objectives. The
 * limits repeat the column lengths and checks of kazan.compliance_drills, so a request that passes validation also
 * fits the database.
 *
 * Bigger picture:
 * Shared by the drill specification, sorts, request DTOs, the objective record and the error values of the
 * compliance domain, which keeps those classes free of string and number literals. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class ComplianceDrillConstant {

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
    private ComplianceDrillConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Tenant column every drill query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KDRL-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Drill title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Kind of exercise, filtered by exact match.
    public static final String FIELD_TYPE = "type";

    // Risk the drill tests, filtered by exact match.
    public static final String FIELD_RISK_ID = "riskId";

    // Playbook the drill exercises, filtered by exact match.
    public static final String FIELD_PLAYBOOK_ID = "playbookId";

    // Date the next run is due, filtered by the overdue flag and offered as a sort.
    public static final String FIELD_NEXT_DUE_ON = "nextDueOn";

    // The name of sortBy that sorts by number, since the text of a key puts KDRL-100 before KDRL-99.
    public static final String SORT_BY_KEY = FIELD_KEY;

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

    // Names the drill ID of an error raised for a missing, foreign or deleted drill.
    public static final String FIELD_DRILL_ID = "drillId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Names the agent of an error raised for an assignee that cannot be fired.
    public static final String FIELD_ASSIGNEE_ID = "assigneeId";

    // Names the user of an error raised for a reviewer who is no active person member.
    public static final String FIELD_REVIEWER_ID = "reviewerId";

    // Names the controls of the objectives that are no controls of the organization.
    public static final String FIELD_CONTROL_IDS = "controlIds";

    // Names the keys of the drills that still test a risk an admin tries to delete.
    public static final String FIELD_DRILL_KEYS = "drillKeys";

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in risk keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest drill title.
    public static final int TITLE_MAX_LENGTH = 255;

    // Longest scenario, Markdown.
    public static final int SCENARIO_MAX_LENGTH = 20000;

    // Fewest objectives; a run without objectives proves nothing, and the column check agrees.
    public static final int OBJECTIVES_MIN_SIZE = 1;

    // Most objectives, which bounds the results a drill run stores.
    public static final int OBJECTIVES_MAX_SIZE = 20;

    // Longest objective description.
    public static final int OBJECTIVE_DESCRIPTION_MAX_LENGTH = 1000;

    // Shortest interval between two drills, in months; the column check agrees.
    public static final int INTERVAL_MONTHS_MIN = 1;

    // Longest interval between two drills, in months; the column check agrees.
    public static final int INTERVAL_MONTHS_MAX = 36;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // A drill cannot be listed without a title.
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";

    // The title fits its column.
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";

    // Every drill names the kind of exercise it is.
    public static final String TYPE_REQUIRED_MESSAGE = "Type is required";

    // Every drill describes the situation it rehearses.
    public static final String SCENARIO_REQUIRED_MESSAGE = "Scenario is required";

    // The scenario fits its column.
    public static final String SCENARIO_SIZE_MESSAGE = "Scenario must not exceed " + SCENARIO_MAX_LENGTH
            + " characters";

    // Every drill tests one risk.
    public static final String RISK_REQUIRED_MESSAGE = "Risk is required";

    // Every drill exercises one playbook.
    public static final String PLAYBOOK_REQUIRED_MESSAGE = "Playbook is required";

    // A drill needs objectives for the agent to grade.
    public static final String OBJECTIVES_REQUIRED_MESSAGE = "Objectives are required; a drill needs at least one "
            + "objective";

    // Bounds the objective list.
    public static final String OBJECTIVES_SIZE_MESSAGE = "A drill needs between " + OBJECTIVES_MIN_SIZE + " and "
            + OBJECTIVES_MAX_SIZE + " objectives";

    // A null entry in the objective list is no objective.
    public static final String OBJECTIVE_REQUIRED_MESSAGE = "An objective must not be null";

    // Every objective says what a run must show.
    public static final String OBJECTIVE_DESCRIPTION_REQUIRED_MESSAGE = "Objective description is required";

    // The objective description fits its limit.
    public static final String OBJECTIVE_DESCRIPTION_SIZE_MESSAGE = "Objective description must not exceed "
            + OBJECTIVE_DESCRIPTION_MAX_LENGTH + " characters";

    // Every objective names the control it proves.
    public static final String OBJECTIVE_CONTROL_REQUIRED_MESSAGE = "Objective control is required";

    // Every drill names the agent that executes its runs.
    public static final String ASSIGNEE_REQUIRED_MESSAGE = "Assignee is required";

    // Every drill names the person who follows its runs.
    public static final String REVIEWER_REQUIRED_MESSAGE = "Reviewer is required";

    // The interval stays within the column check.
    public static final String INTERVAL_MONTHS_RANGE_MESSAGE = "Interval must be between " + INTERVAL_MONTHS_MIN
            + " and " + INTERVAL_MONTHS_MAX + " months";

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH
            + " characters";
}
