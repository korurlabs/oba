package com.korur.oba.apps.kazan.dailyupdate.constant;

/**
 * Log message constants for daily update domain exceptions.
 */
public final class DailyUpdateExceptionLogConstant {

    private DailyUpdateExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for when an update is not found or not visible to the user.
     */
    public static final String DAILY_UPDATE_NOT_FOUND = "Daily update not found: {}";

    /**
     * Log message for when a request lists the same ticket twice.
     */
    public static final String DAILY_UPDATE_DUPLICATE_TICKET = "Daily update lists a ticket twice: ticketId={}";

    /**
     * Log message for when a user edits or deletes another user's update.
     */
    public static final String DAILY_UPDATE_NOT_AUTHOR = "User is not the author of daily update: dailyUpdateId={}, userId={}";

    /**
     * Log message for when a ticket is missing or on a board the user is not a member of.
     */
    public static final String DAILY_UPDATE_TICKETS_NOT_ACCESSIBLE = "Daily update tickets not found or not accessible: {}";

    /**
     * Log message for when the list window is inverted.
     */
    public static final String DAILY_UPDATE_FROM_AFTER_TO = "Daily update from date after to date: from={}, to={}";

    /**
     * Log message for when a request breaks a size or range limit.
     */
    public static final String DAILY_UPDATE_LIMIT_EXCEEDED = "Daily update exceeds a limit: field={}, limit={}";

    /**
     * Log message for when the not-posted list is asked for a day after today.
     */
    public static final String DAILY_UPDATE_REPORT_DATE_IN_FUTURE = "Daily update report date is in the future: date={}, today={}";

    /**
     * Log message for when a member tries to nudge themselves.
     */
    public static final String DAILY_UPDATE_NUDGE_SELF = "Daily update nudge to oneself refused: organizationId={}, userId={}";

    /**
     * Log message for when the nudged user is not a member expected to post,
     * or has no Kazan access in the organization.
     */
    public static final String DAILY_UPDATE_NUDGE_RECIPIENT_NOT_FOUND = "Daily update nudge recipient is not an expected poster with Kazan access: organizationId={}, recipientId={}";

    /**
     * Log message for when the nudged member already posted that day.
     */
    public static final String DAILY_UPDATE_NUDGE_RECIPIENT_POSTED = "Daily update nudge recipient already posted: recipientId={}, day={}";

    /**
     * Log message for when the member was already nudged that day.
     */
    public static final String DAILY_UPDATE_NUDGE_ALREADY_SENT = "Daily update nudge already sent: organizationId={}, recipientId={}, day={}";

    /**
     * Log message for when a concurrent nudge took the day's row first.
     */
    public static final String DAILY_UPDATE_NUDGE_RACE_LOST = "Daily update nudge lost to a concurrent nudge: organizationId={}, recipientId={}, day={}, cause={}";

    /**
     * Log message for when the nudge push could not be handed to the push dispatch.
     */
    public static final String DAILY_UPDATE_NUDGE_PUSH_FAILED = "Daily update nudge push failed: organizationId={}, nudgeId={}, recipientId={}";

    /**
     * Log message for when the agent of a notice is no agent of the organization any more.
     */
    public static final String AGENT_NOT_FOUND = "Agent of a notice not found in the organization: organizationId={}, agentUserId={}";

    /**
     * Log message for when the account of the agent of a notice is disabled.
     */
    public static final String AGENT_NOT_ACTIVE = "Agent of a notice is not active: organizationId={}, agentUserId={}";

    /**
     * Log message for when an agent's notice is not posted because the organization has no Updates channel.
     */
    public static final String AGENT_NOTICE_CHANNEL_ABSENT = "Agent notice not posted, the organization has no Updates channel: organizationId={}, agentUserId={}, ticket={}";

    /**
     * Log message for when an agent's notice is not posted because none of its recipients can read the Updates channel.
     */
    public static final String AGENT_NOTICE_NOBODY_CAN_READ = "Agent notice not posted, no recipient can read the Updates channel: organizationId={}, agentUserId={}, ticket={}";

    /**
     * Log message for when a duty run's notice is refused because the organization has no Updates channel.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_CHANNEL_ABSENT = "Duty notice refused, the organization has no Updates channel: organizationId={}, runId={}";

    /**
     * Log message for when a duty run's notice is refused because the person it names cannot read the Updates channel.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_NOBODY_CAN_READ = "Duty notice refused, the named person cannot read the Updates channel: organizationId={}, runId={}";

    /**
     * Log message for when an agent's card gets no line for a ticket, because the ticket is gone or on a board the
     * agent is not a member of, so the agent may not name it on an update.
     */
    public static final String AGENT_CARD_TICKET_HIDDEN_OR_GONE = "Agent card line not written, the agent may not name the ticket on an update or it is gone: organizationId={}, agentUserId={}, ticketId={}, phase={}";

    /**
     * Log message for when an agent's card gets no line for a ticket, because the agent is no longer among its
     * assignees, so a person who took the ticket over keeps the progress they set.
     */
    public static final String AGENT_CARD_TICKET_NOT_ASSIGNED = "Agent card line not written, the agent is not assigned to the ticket: organizationId={}, agentUserId={}, ticketId={}, phase={}";

    /**
     * Log message for when an agent's card gets no line for a ticket, because the card already names the most
     * tickets an update may name.
     */
    public static final String AGENT_CARD_FULL = "Agent card line not written, the card names the most tickets an update may name: organizationId={}, agentUserId={}, ticketId={}, phase={}";

    /**
     * Log message for when an agent's card already shows a phase on the ticket's line, so nothing is written.
     */
    public static final String AGENT_CARD_LINE_UNCHANGED = "Agent card line already shows the phase: organizationId={}, agentUserId={}, ticketId={}, phase={}";

    /**
     * Log message for when a chat reply is no input for an agent, because an agent wrote it.
     */
    public static final String AGENT_INPUT_SKIPPED_AUTHOR_IS_AN_AGENT = "Agent input skipped, an agent wrote the reply: reply {}";

    /**
     * Log message for when a chat reply is no input for an agent, because it is not in an agent's thread in the
     * Updates channel, or was edited or deleted since it was sent.
     */
    public static final String AGENT_INPUT_SKIPPED_NOT_IN_AN_AGENT_THREAD = "Agent input skipped, the reply is not in an agent's thread in the Updates channel, or was edited or deleted since: reply {}";

    /**
     * Log message for when a chat reply is no input for an agent, because it does not mention the thread's agent.
     */
    public static final String AGENT_INPUT_SKIPPED_AGENT_NOT_MENTIONED = "Agent input skipped, the reply does not mention the thread's agent: reply {}, agent {}";
}
