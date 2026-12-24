package com.korur.oba.apps.kazan.ticket.constant;

/**
 * Constants for ticket field names used in error messages and validation.
 * <p>
 * These constants provide consistent field naming across the ticket domain,
 * particularly useful for exception error value maps.
 */
public final class TicketConstant {

    private TicketConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Field name constant for ticket ID.
     */
    public static final String FIELD_TICKET_ID = "ticketId";

    /**
     * Field name constant for ticket key.
     */
    public static final String FIELD_TICKET_KEY = "key";

    /**
     * Field name constant for board ID.
     */
    public static final String FIELD_BOARD_ID = "boardId";

    /**
     * Field name constant for sprint ID.
     */
    public static final String FIELD_SPRINT_ID = "sprintId";

    /**
     * Field name constant for backlog ID.
     */
    public static final String FIELD_BACKLOG_ID = "backlogId";

    /**
     * Field name constant for ticket title.
     */
    public static final String FIELD_TITLE = "title";

    /**
     * Field name constant for ticket status.
     */
    public static final String FIELD_STATUS = "status";

    /**
     * Field name constant for ticket priority.
     */
    public static final String FIELD_PRIORITY = "priority";

    /**
     * Field name constant for ticket type.
     */
    public static final String FIELD_TYPE = "type";

    /**
     * Field name constant for the type a ticket has before an update.
     */

    /**
     * Field name constant for assignee ID.
     */
    public static final String FIELD_ASSIGNEE_ID = "assigneeId";

    /**
     * Field name constant for reviewer ID.
     */
    public static final String FIELD_REVIEWER_ID = "reviewerId";

    /**
     * Field name constant for parent ticket ID.
     */
    public static final String FIELD_PARENT_TICKET_ID = "parentTicketId";

    /**
     * Field name constant for ticket's old order.
     */
    public static final String FIELD_OLD_ORDER = "oldOrder";

    /**
     * Field name constant for ticket's new order.
     */
    public static final String FIELD_NEW_ORDER = "newOrder";

    /**
     * Field name constant for requested ticket count in bulk operations.
     */
    public static final String FIELD_REQUESTED_COUNT = "requestedCount";

    /**
     * Field name constant for found ticket count in bulk operations.
     */
    public static final String FIELD_FOUND_COUNT = "foundCount";

    /**
     * Field name constant for the key an external monitoring source gives an incident ticket.
     */
    public static final String FIELD_INCIDENT_KEY = "incidentKey";

    /**
     * Field name constant for the sub-ticket move mode of a move request.
     */
    public static final String FIELD_SUB_TICKET_MODE = "subTicketMode";

    /**
     * Field name constant for the sub-ticket IDs a move request names.
     */
    public static final String FIELD_SUB_TICKET_IDS = "subTicketIds";

    /**
     * Field name constant for the keys of the tickets a refused move names.
     */
    public static final String FIELD_TICKET_KEYS = "ticketKeys";

    /**
     * Field name constant for the fields a refused write still needs.
     */
    public static final String FIELD_MISSING_FIELDS = "missingFields";

    /**
     * Field name constant for the root cause analysis of an incident.
     */
    public static final String FIELD_RCA = "rca";

    /**
     * Field name constant for the lessons learned from an incident.
     */
    public static final String FIELD_LESSONS_LEARNED = "lessonsLearned";

    /**
     * Field name constant for the control whose work a ticket carries out.
     */
    public static final String FIELD_CONTROL_ID = "controlId";

    /**
     * Field name constant for the vulnerability a ticket fixes.
     */
    public static final String FIELD_VULNERABILITY_ID = "vulnerabilityId";

    /**
     * Purpose:
     * The ticket page inside Kazan; the ticket key follows it.
     *
     * Bigger picture:
     * The key must be encoded as a path segment, because a board prefix may hold any character and a space,
     * "?" or "../" in it would break the link or lead to another page.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    public static final String TICKET_PATH_PREFIX = "/ticket/";

    /**
     * Purpose:
     * Stands between the key and the title in a ticket's label.
     *
     * Bigger picture:
     * Ticket keys normally hold no space, so one space keeps the two apart.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    public static final String TICKET_LABEL_SEPARATOR = " ";

    /**
     * The longest key the key filter of the ticket list accepts; a stored key is at most 50 characters.
     */
    public static final int KEY_FILTER_MAX_LENGTH = 50;

    /**
     * Validation message of a key filter longer than {@link #KEY_FILTER_MAX_LENGTH}.
     */
    public static final String KEY_FILTER_SIZE_MESSAGE = "Key filter must be at most 50 characters";

    /**
     * The most keys the keys filter of the ticket list takes in one request; a daily update
     * holds at most 30 lines.
     */
    public static final int KEYS_FILTER_MAX_SIZE = 100;

    /**
     * Validation message of a keys filter with more than {@link #KEYS_FILTER_MAX_SIZE} keys.
     */
    public static final String KEYS_FILTER_SIZE_MESSAGE = "Keys filter must hold at most 100 keys";

    /**
     * The most assignees one ticket takes. Every assignee added gets an inbox notification and a live
     * badge signal, both worked off on shared executors, so the limit bounds what one request queues there.
     */
    public static final int ASSIGNEE_IDS_MAX_SIZE = 50;

    /**
     * Validation message of an assignee list with more than {@link #ASSIGNEE_IDS_MAX_SIZE} users.
     */
    public static final String ASSIGNEE_IDS_SIZE_MESSAGE = "A ticket takes at most 50 assignees";

    /**
     * The most reviewers one ticket takes. Each sent reviewer is checked against the stored ones and
     * against the organization's members while the request holds a database connection, so the limit
     * bounds that work.
     */
    public static final int REVIEWER_IDS_MAX_SIZE = 50;

    /**
     * Validation message of a reviewer list with more than {@link #REVIEWER_IDS_MAX_SIZE} users.
     */
    public static final String REVIEWER_IDS_SIZE_MESSAGE = "A ticket takes at most 50 reviewers";

    /**
     * The most labels one ticket takes. Each sent label is checked against the stored ones and looked up
     * in the organization while the request holds a database connection, so the limit bounds that work.
     */
    public static final int LABEL_IDS_MAX_SIZE = 50;

    /**
     * Validation message of a label list with more than {@link #LABEL_IDS_MAX_SIZE} labels.
     */
    public static final String LABEL_IDS_SIZE_MESSAGE = "A ticket takes at most 50 labels";

    /**
     * The wildcard of a LIKE pattern, put around the escaped search text.
     */
    public static final String LIKE_WILDCARD = "%";

    /**
     * The escape character of the LIKE patterns of the ticket search.
     */
    public static final char LIKE_ESCAPE = '\\';

    /**
     * The characters LIKE reads as wildcards, and the escape character itself.
     */
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    /**
     * Prefixes each matched special character with the escape character.
     */
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    /**
     * Field name constant for the drill details of a ticket.
     */
    public static final String FIELD_DRILL = "drill";

    /**
     * Field name constant for the runbook ID of a DRILL ticket.
     */
    public static final String FIELD_RUNBOOK_ID = "runbookId";

    /**
     * Field name constant for the playbook ID of an INCIDENT ticket and of a drill.
     */
    public static final String FIELD_PLAYBOOK_ID = "playbookId";

    /**
     * Field name constant for the hypothesis of a chaos experiment.
     */
    public static final String FIELD_HYPOTHESIS = "hypothesis";

    /**
     * Field name constant for the scope of a chaos experiment.
     */
    public static final String FIELD_SCOPE = "scope";

    /**
     * Field name constant for the allowed faults of a chaos experiment.
     */
    public static final String FIELD_ALLOWED_FAULTS = "allowedFaults";

    /**
     * Field name constant for the abort conditions of a chaos experiment.
     */
    public static final String FIELD_ABORT_CONDITIONS = "abortConditions";

    /**
     * Field name constant for the rollback of a chaos experiment.
     */
    public static final String FIELD_ROLLBACK = "rollback";

    /**
     * Field name constant for the outcome of a drill.
     */
    public static final String FIELD_OUTCOME = "outcome";

    /**
     * Error value key naming the request fields a drill type misses or does not take.
     */
    public static final String FIELD_FIELDS = "fields";

    /**
     * Fewest months between a drill's completion and the next drill.
     */
    public static final int DRILL_INTERVAL_MONTHS_MIN = 1;

    /**
     * Most months between a drill's completion and the next drill, so a recurring drill repeats at least every
     * three years.
     */
    public static final int DRILL_INTERVAL_MONTHS_MAX = 36;

    /**
     * Most characters of a chaos experiment's hypothesis.
     */
    public static final int DRILL_HYPOTHESIS_MAX_LENGTH = 2000;

    /**
     * Most characters of a chaos experiment's scope, as long as a runbook step's instructions.
     */
    public static final int DRILL_SCOPE_MAX_LENGTH = 5000;

    /**
     * Most characters of a chaos experiment's allowed faults.
     */
    public static final int DRILL_ALLOWED_FAULTS_MAX_LENGTH = 2000;

    /**
     * Most characters of a chaos experiment's abort conditions.
     */
    public static final int DRILL_ABORT_CONDITIONS_MAX_LENGTH = 2000;

    /**
     * Most characters of a chaos experiment's rollback, as long as a runbook step's instructions.
     */
    public static final int DRILL_ROLLBACK_MAX_LENGTH = 5000;

    /**
     * Most characters of a drill's scenario.
     */
    public static final int DRILL_SCENARIO_MAX_LENGTH = 5000;

    /**
     * Most characters of a drill's success criteria.
     */
    public static final int DRILL_SUCCESS_CRITERIA_MAX_LENGTH = 5000;

    /**
     * Validation message for a drill interval outside its range.
     */
    public static final String DRILL_INTERVAL_MONTHS_MESSAGE = "Interval months must be between "
            + DRILL_INTERVAL_MONTHS_MIN + " and " + DRILL_INTERVAL_MONTHS_MAX;

    /**
     * Validation message for a hypothesis over its length limit.
     */
    public static final String DRILL_HYPOTHESIS_SIZE_MESSAGE = "Hypothesis must not exceed "
            + DRILL_HYPOTHESIS_MAX_LENGTH + " characters";

    /**
     * Validation message for a scope over its length limit.
     */
    public static final String DRILL_SCOPE_SIZE_MESSAGE = "Scope must not exceed " + DRILL_SCOPE_MAX_LENGTH
            + " characters";

    /**
     * Validation message for allowed faults over their length limit.
     */
    public static final String DRILL_ALLOWED_FAULTS_SIZE_MESSAGE = "Allowed faults must not exceed "
            + DRILL_ALLOWED_FAULTS_MAX_LENGTH + " characters";

    /**
     * Validation message for abort conditions over their length limit.
     */
    public static final String DRILL_ABORT_CONDITIONS_SIZE_MESSAGE = "Abort conditions must not exceed "
            + DRILL_ABORT_CONDITIONS_MAX_LENGTH + " characters";

    /**
     * Validation message for a rollback over its length limit.
     */
    public static final String DRILL_ROLLBACK_SIZE_MESSAGE = "Rollback must not exceed " + DRILL_ROLLBACK_MAX_LENGTH
            + " characters";

    /**
     * Validation message for a scenario over its length limit.
     */
    public static final String DRILL_SCENARIO_SIZE_MESSAGE = "Scenario must not exceed " + DRILL_SCENARIO_MAX_LENGTH
            + " characters";

    /**
     * Validation message for success criteria over their length limit.
     */
    public static final String DRILL_SUCCESS_CRITERIA_SIZE_MESSAGE = "Success criteria must not exceed "
            + DRILL_SUCCESS_CRITERIA_MAX_LENGTH + " characters";
}
