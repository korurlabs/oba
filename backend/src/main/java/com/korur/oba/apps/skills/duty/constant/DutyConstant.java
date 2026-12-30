package com.korur.oba.apps.skills.duty.constant;

/**
 * Purpose:
 * Holds the limits, patterns and messages of a duty, so the entity and the checks on a request share one definition.
 * It also holds the name of the entity field that orders the list of duties.
 *
 * Bigger picture:
 * The lengths, the runs per day, the ticket starts per week and the workflow name pattern equal the columns and checks
 * of skills.duties, so a value the database would refuse is refused as a broken rule on its field.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-29
 */
public final class DutyConstant {

    private DutyConstant() {
    }

    public static final int NAME_MAX_LENGTH = 120;
    public static final int GOAL_MAX_LENGTH = 4000;
    public static final int WORKFLOW_NAME_MAX_LENGTH = 64;
    public static final int RUNS_PER_DAY_MIN = 1;
    public static final int RUNS_PER_DAY_MAX = 10;
    public static final int TICKET_STARTS_PER_WEEK_MIN = 0;
    public static final int TICKET_STARTS_PER_WEEK_MAX = 20;

    // At least one character that is not a space of any kind. A blank check alone lets no-break spaces through, and
    // a text of only those reads as empty.
    public static final String CONTENT_PATTERN = "(?s).*[^\\s\\p{Z}].*";
    public static final String WORKFLOW_NAME_PATTERN = "[a-z0-9][a-z0-9-]{0,63}";
    // Checked as text, because a time read with the pattern HH:mm takes 24:00 as midnight and would store a wrong time.
    public static final String START_TIME_PATTERN = "([01][0-9]|2[0-3]):[0-5][0-9]";

    public static final String NAME_REQUIRED_MESSAGE = "Name is required";
    public static final String NAME_SIZE_MESSAGE = "Name can not be longer than 120 characters";
    public static final String GOAL_REQUIRED_MESSAGE = "Goal is required";
    public static final String GOAL_SIZE_MESSAGE = "Goal can not be longer than 4000 characters";
    public static final String VISIBLE_TEXT_MESSAGE = "Invisible and control characters are not allowed";
    public static final String WORKFLOW_NAME_REQUIRED_MESSAGE = "Workflow name is required";
    public static final String WORKFLOW_NAME_PATTERN_MESSAGE = "Workflow name must be 1 to 64 lower-case letters, digits and hyphens, and must not start with a hyphen";
    public static final String RUNS_PER_DAY_MESSAGE = "Runs per day must be from 1 to 10";
    public static final String TICKET_STARTS_PER_WEEK_MESSAGE = "Ticket starts per week must be from 0 to 20";
    public static final String AGENT_REQUIRED_MESSAGE = "Agent is required";
    public static final String NAMED_USER_REQUIRED_MESSAGE = "Named person is required";
    public static final String REPOSITORY_REQUIRED_MESSAGE = "Repository is required";
    public static final String START_TIME_REQUIRED_MESSAGE = "Start time is required";
    public static final String START_TIME_PATTERN_MESSAGE = "Start time must be a time of day as HH:mm, from 00:00 to 23:59";

    // The entity attribute the list of duties is sorted by.
    public static final String FIELD_CREATED_AT = "createdAt";
}
