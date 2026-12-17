package com.korur.oba.apps.kazan.playbook.constant;

/**
 * Purpose:
 * Holds the field names, limits and validation messages of the playbooks of an
 * organization and their runbook sets. The limits repeat the column lengths of
 * kazan.playbooks, so a request that passes validation also fits the database.
 *
 * Bigger picture:
 * Shared by the playbook specification, sorts, request DTOs and the error values of the playbook domain, which keeps those classes free of string and
 * number literals. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
public final class PlaybookConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    private PlaybookConstant() {
    }

    // -------------------------------------------------------------------------
    // Entity Fields, For Specifications And Sorts
    // -------------------------------------------------------------------------

    // Tenant column every playbook query is scoped by.
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    // Sequence number behind the key, used to sort keys numerically.
    public static final String FIELD_NUMBER = "number";

    // Human key such as KPBK-01, filtered by exact match.
    public static final String FIELD_KEY = "key";

    // Playbook title, matched by search and offered as a sort.
    public static final String FIELD_TITLE = "title";

    // Last change time, offered as a sort.
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // The controls a playbook carries out, joined by the control filter of the list.
    public static final String FIELD_CONTROLS = "controls";

    // The name of sortBy that sorts by number, since the text of a key puts KPBK-100 before KPBK-99.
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

    // Names the playbook ID of an error raised for a missing, foreign or deleted playbook.
    public static final String FIELD_PLAYBOOK_ID = "playbookId";

    // Key of the stored version in the error values of a write based on an older version.
    public static final String FIELD_VERSION = "version";

    // The request field of the runbook set; a runbook listed twice, or one that is no live runbook of the
    // organization, is refused on it, naming the runbook IDs.
    public static final String FIELD_RUNBOOK_IDS = "runbookIds";

    // Names the control IDs a write refused because they are no controls of the organization.
    public static final String FIELD_CONTROL_IDS = "controlIds";

    // Names the keys of the open incident and drill tickets that still use a playbook an admin tries to delete.
    public static final String FIELD_TICKET_KEYS = "ticketKeys";

    // Names the system keys of the alert routes that still name a playbook an admin tries to delete.
    public static final String FIELD_ALERT_ROUTE_SYSTEM_KEYS = "alertRouteSystemKeys";

    // -------------------------------------------------------------------------
    // Limits
    // -------------------------------------------------------------------------

    // Prefix in force at creation, a hyphen and the number with at least two digits, as in runbook keys.
    public static final String KEY_FORMAT = "%s-%02d";

    // Longest key; the column uses the same limit.
    public static final int KEY_MAX_LENGTH = 32;

    // Longest playbook title.
    public static final int TITLE_MAX_LENGTH = 255;

    // Longest description of the scenario, Markdown.
    public static final int DESCRIPTION_MAX_LENGTH = 20000;

    // Fewest runbooks; a playbook without runbooks gives the agent nothing to choose from.
    public static final int RUNBOOK_IDS_MIN_SIZE = 1;

    // Most runbooks, which bounds what an agent weighs in one response.
    public static final int RUNBOOK_IDS_MAX_SIZE = 20;

    // Most controls one playbook may name, so one body cannot make the link check read an unbounded number of rows.
    public static final int CONTROL_IDS_MAX_SIZE = 50;

    // Longest search text.
    public static final int SEARCH_MAX_LENGTH = 255;

    // -------------------------------------------------------------------------
    // Validation Messages
    // -------------------------------------------------------------------------

    // A playbook cannot be listed without a title.
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";

    // The title fits its column.
    public static final String TITLE_SIZE_MESSAGE = "Title must not exceed " + TITLE_MAX_LENGTH + " characters";

    // The description fits its column.
    public static final String DESCRIPTION_SIZE_MESSAGE = "Description must not exceed " + DESCRIPTION_MAX_LENGTH
            + " characters";

    // A playbook needs runbooks for the agent to choose from.
    public static final String RUNBOOK_IDS_REQUIRED_MESSAGE = "Runbook ids are required; a playbook needs at least "
            + "one runbook";

    // Bounds the runbook set.
    public static final String RUNBOOK_IDS_SIZE_MESSAGE = "A playbook needs between " + RUNBOOK_IDS_MIN_SIZE + " and "
            + RUNBOOK_IDS_MAX_SIZE + " runbooks";

    // A null element of the list names no runbook.
    public static final String RUNBOOK_ID_REQUIRED_MESSAGE = "Runbook id is required";

    // The controls are part of every full write, so an empty list is sent for none.
    public static final String CONTROL_IDS_REQUIRED_MESSAGE = "Control ids are required; send an empty list for none";

    // Bounds the control list.
    public static final String CONTROL_IDS_SIZE_MESSAGE = "A playbook may name at most " + CONTROL_IDS_MAX_SIZE
            + " controls";

    // A null entry in the control list names no control.
    public static final String CONTROL_ID_REQUIRED_MESSAGE = "A control id must not be null";

    // The search text stays within a bounded LIKE pattern.
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed " + SEARCH_MAX_LENGTH + " characters";

    // The key filter cannot be longer than any key.
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most " + KEY_MAX_LENGTH
            + " characters";
}
