package com.korur.oba.apps.kazan.runbook.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the runbooks of an
 * organization and their steps. The limits repeat the column lengths of
 * kazan.runbooks, so a request that passes validation also fits the database.
 *
 * Bigger picture:
 * Shared by the runbook specification, sorts, request DTOs, the step record and the
 * error values of the runbook domain, which keeps those classes free of string and
 * number literals. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
public final class RunbookConstant {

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
    private RunbookConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Tenant column every runbook query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KRBK-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Runbook title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Last change time, offered as a sort.
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // The controls a runbook carries out, joined by the control filter of the list.
    public static final String FIELD_CONTROLS = "controls";

    // The assets a runbook acts on, joined by the asset filter of the list.
    public static final String FIELD_ASSETS = "assets";

    // The name of sortBy that sorts by number, since the text of a key puts KRBK-100 before KRBK-99.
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

    // Names the runbook ID of an error raised for a missing, foreign or deleted runbook.
    public static final String FIELD_RUNBOOK_ID = "runbookId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // Names the keys of the open drill tickets that still use a runbook an admin tries to delete.
    public static final String FIELD_TICKET_KEYS = "ticketKeys";

    // Names the keys of the vulnerabilities that still use a runbook an admin tries to delete.
    public static final String FIELD_VULNERABILITY_KEYS = "vulnerabilityKeys";

    // Names the keys of the playbooks that still list a runbook an admin tries to delete.
    public static final String FIELD_PLAYBOOK_KEYS = "playbookKeys";

    // Names the control IDs a write refused because they are no controls of the organization.
    public static final String FIELD_CONTROL_IDS = "controlIds";

    // Names the asset IDs a write refused because they are no active inventory assets of the organization.
    public static final String FIELD_ASSET_IDS = "assetIds";

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in risk keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest runbook title.
    public static final int TITLE_MAX_LENGTH = 255;

    // Longest description, Markdown.
    public static final int DESCRIPTION_MAX_LENGTH = 20000;

    // Fewest steps; a runbook without steps gives the agent nothing to perform.
    public static final int STEPS_MIN_SIZE = 1;

    // Most steps, which bounds what an agent works through in one drill.
    public static final int STEPS_MAX_SIZE = 50;

    // Most controls one runbook may name, so one body cannot make the link check read an unbounded number of rows.
    public static final int CONTROL_IDS_MAX_SIZE = 50;

    // Most assets one runbook may name, for the same reason.
    public static final int ASSET_IDS_MAX_SIZE = 50;

    // Longest step title.
    public static final int STEP_TITLE_MAX_LENGTH = 255;

    // Longest step instructions.
    public static final int STEP_INSTRUCTIONS_MAX_LENGTH = 5000;

    // Longest shell command of a step.
    public static final int STEP_COMMAND_MAX_LENGTH = 5000;

    // Longest expected outcome of a step.
    public static final int STEP_EXPECTED_OUTCOME_MAX_LENGTH = 1000;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // A runbook cannot be listed without a title.
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";

    // The title fits its column.
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";

    // The description fits its column.
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + DESCRIPTION_MAX_LENGTH
            + " characters";

    // A runbook needs steps for the agent to perform.
    public static final String STEPS_REQUIRED_MESSAGE = "Steps are required; a runbook needs at least one step";

    // Bounds the step list.
    public static final String STEPS_SIZE_MESSAGE = "A runbook needs between " + STEPS_MIN_SIZE + " and "
            + STEPS_MAX_SIZE + " steps";

    // A null entry in the step list is no step.
    public static final String STEP_REQUIRED_MESSAGE = "A step must not be null";

    // Every step has a title.
    public static final String STEP_TITLE_REQUIRED_MESSAGE = "Step title is required";

    // The step title fits its limit.
    public static final String STEP_TITLE_SIZE_MESSAGE = "Step title must not exceed " + STEP_TITLE_MAX_LENGTH
            + " characters";

    // Every step tells the agent what to do.
    public static final String STEP_INSTRUCTIONS_REQUIRED_MESSAGE = "Step instructions are required";

    // The step instructions fit their limit.
    public static final String STEP_INSTRUCTIONS_SIZE_MESSAGE = "Step instructions must not exceed "
            + STEP_INSTRUCTIONS_MAX_LENGTH + " characters";

    // A command is optional, but a sent one must hold text.
    public static final String STEP_COMMAND_BLANK_MESSAGE = "Step command must not be blank; leave it out instead";

    // The step command fits its limit.
    public static final String STEP_COMMAND_SIZE_MESSAGE = "Step command must not exceed " + STEP_COMMAND_MAX_LENGTH
            + " characters";

    // Every step says what success looks like, so the agent can grade it.
    public static final String STEP_EXPECTED_OUTCOME_REQUIRED_MESSAGE = "Step expected outcome is required";

    // The expected outcome fits its limit.
    public static final String STEP_EXPECTED_OUTCOME_SIZE_MESSAGE = "Step expected outcome must not exceed "
            + STEP_EXPECTED_OUTCOME_MAX_LENGTH + " characters";

    // The controls are part of every full write, so an empty list is sent for none.
    public static final String CONTROL_IDS_REQUIRED_MESSAGE = "Control ids are required; send an empty list for none";

    // Bounds the control list.
    public static final String CONTROL_IDS_SIZE_MESSAGE = "A runbook may name at most " + CONTROL_IDS_MAX_SIZE
            + " controls";

    // A null entry in the control list names no control.
    public static final String CONTROL_ID_REQUIRED_MESSAGE = "A control id must not be null";

    // The assets are part of every full write, so an empty list is sent for none.
    public static final String ASSET_IDS_REQUIRED_MESSAGE = "Asset ids are required; send an empty list for none";

    // Bounds the asset list.
    public static final String ASSET_IDS_SIZE_MESSAGE = "A runbook may name at most " + ASSET_IDS_MAX_SIZE
            + " assets";

    // A null entry in the asset list names no asset.
    public static final String ASSET_ID_REQUIRED_MESSAGE = "An asset id must not be null";

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH
            + " characters";
}
