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
     * Field name constant for the description of a ticket.
     */
    public static final String FIELD_DESCRIPTION = "description";

    /**
     * Field name constant for the drill details of a ticket.
     */
    public static final String FIELD_DRILL = "drill";

    /**
     * Field name constant for the risk IDs of a DRILL ticket.
     */
    public static final String FIELD_RISK_IDS = "riskIds";

    /**
     * Field name constant for the control IDs of a DRILL ticket.
     */
    public static final String FIELD_CONTROL_IDS = "controlIds";

    /**
     * Field name constant for the playbook ID of a DRILL ticket.
     */
    public static final String FIELD_PLAYBOOK_ID = "playbookId";

    /**
     * Longest description a ticket may hold, the playbook section added to a DRILL ticket included.
     */
    public static final int DESCRIPTION_MAX_LENGTH = 10000;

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
     * Most risks, and most controls, one DRILL ticket may prove, so its description and its evidence stay
     * readable.
     */
    public static final int DRILL_LINKS_MAX = 20;

    /**
     * Validation message for a drill without a drill type.
     */
    public static final String DRILL_TYPE_REQUIRED_MESSAGE = "Drill type is required";

    /**
     * Validation message for a drill without a playbook.
     */
    public static final String DRILL_PLAYBOOK_REQUIRED_MESSAGE = "Playbook is required";

    /**
     * Validation message for a drill interval outside its range.
     */
    public static final String DRILL_INTERVAL_MONTHS_MESSAGE = "Interval months must be between "
            + DRILL_INTERVAL_MONTHS_MIN + " and " + DRILL_INTERVAL_MONTHS_MAX;

    /**
     * Validation message for too many risks on a DRILL ticket.
     */
    public static final String DRILL_RISKS_SIZE_MESSAGE = "A drill proves at most " + DRILL_LINKS_MAX + " risks";

    /**
     * Validation message for too many controls on a DRILL ticket.
     */
    public static final String DRILL_CONTROLS_SIZE_MESSAGE = "A drill proves at most " + DRILL_LINKS_MAX
            + " controls";
}
