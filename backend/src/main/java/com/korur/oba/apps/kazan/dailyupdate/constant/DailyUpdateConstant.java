package com.korur.oba.apps.kazan.dailyupdate.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Field names, limits and summary text constants for the daily update domain.
 */
public final class DailyUpdateConstant {

    private DailyUpdateConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Field name constant for daily update ID.
     */
    public static final String FIELD_DAILY_UPDATE_ID = "dailyUpdateId";

    /**
     * Field name constant for ticket ID.
     */
    public static final String FIELD_TICKET_ID = "ticketId";

    /**
     * Entity field name of the creation time, by which the feed is sorted.
     */
    public static final String FIELD_CREATED_AT = "createdAt";

    /**
     * Field name constant for author ID.
     */
    public static final String FIELD_AUTHOR_ID = "authorId";

    /**
     * Field name constant for the list window start.
     */
    public static final String FIELD_FROM = "from";

    /**
     * Field name constant for the list window end.
     */
    public static final String FIELD_TO = "to";

    /**
     * Field name constant for the reported day of the not-posted list.
     */
    public static final String FIELD_DATE = "date";

    /**
     * Field name constant for the reporter's current day, against which the reported day is checked.
     */
    public static final String FIELD_TODAY = "today";

    /**
     * Field name constant for the ticket lines of a request.
     */
    public static final String FIELD_TICKETS = "tickets";

    /**
     * Field name constant for the percentage of a ticket line.
     */
    public static final String FIELD_PERCENTAGE = "percentage";

    /**
     * Field name constant for the note of a ticket line.
     */
    public static final String FIELD_NOTE = "note";

    /**
     * Field name constant for the focus text.
     */
    public static final String FIELD_FOCUS = "focus";

    /**
     * Field name constant for the questions text.
     */
    public static final String FIELD_QUESTIONS = "questions";

    /**
     * Most ticket lines one update may hold, on create and edit.
     */
    public static final int MAX_TICKETS = 30;

    /**
     * Most active tickets suggested for a new update; equal to MAX_TICKETS so
     * that every suggestion fits in one update.
     */
    public static final int MAX_SUGGESTED_TICKETS = MAX_TICKETS;

    /**
     * Longest note of one ticket line, in characters.
     */
    public static final int MAX_NOTE_LENGTH = 500;

    /**
     * Longest focus or questions text, in characters.
     */
    public static final int MAX_TEXT_LENGTH = 2000;

    /**
     * Lowest percentage of a ticket line.
     */
    public static final int MIN_PERCENTAGE = 0;

    /**
     * Highest percentage of a ticket line.
     */
    public static final int MAX_PERCENTAGE = 100;

    /**
     * Heading of the summary section that lists the ticket lines and their notes.
     */
    public static final String SUMMARY_HEADING_TICKETS = "1. Which ticket am I working on?";

    /**
     * Heading of the summary section that holds the focus text.
     */
    public static final String SUMMARY_HEADING_FOCUS = "2. What will I focus on today?";

    /**
     * Heading of the summary section that lists the percentage of each ticket.
     */
    public static final String SUMMARY_HEADING_PERCENTAGES = "3. Percentage status of ticket(s)";

    /**
     * Heading of the summary section that holds the questions text.
     */
    public static final String SUMMARY_HEADING_QUESTIONS = "4. Any questions to my colleagues?";

    /**
     * Bullet text of a summary section with nothing in it.
     */
    public static final String SUMMARY_NONE = "None";

    /**
     * Prefix of a bullet directly under a summary heading.
     */
    public static final String SUMMARY_BULLET = "   - ";

    /**
     * Prefix of a note bullet under a ticket bullet.
     */
    public static final String SUMMARY_SUB_BULLET = "     - ";

    /**
     * Separator between a ticket key and its title or percentage in a bullet.
     */
    public static final String SUMMARY_KEY_SEPARATOR = ": ";

    /**
     * Suffix of a percentage in the summary.
     */
    public static final String SUMMARY_PERCENT_SUFFIX = "%";

    /**
     * Line break between the lines of the summary; a plain newline, so the text
     * pastes the same on every platform.
     */
    public static final String SUMMARY_LINE_BREAK = "\n";

    /**
     * Time of day in {@link com.korur.oba.dojo.time.BusinessCalendar#ZONE} by
     * which a member's first update of the day must be posted; an update at
     * this time or later is late.
     */
    public static final LocalTime POSTING_DEADLINE = LocalTime.of(10, 30);

    /**
     * Organization roles expected to post an update every workday. GUEST is
     * left out because guests take no part in the team's daily work.
     */
    public static final Set<OrganizationMemberRole> EXPECTED_POSTER_ROLES = Set.of(
            OrganizationMemberRole.OWNER,
            OrganizationMemberRole.ADMIN,
            OrganizationMemberRole.MEMBER);

    /**
     * Field name constant for the nudged member.
     */
    public static final String FIELD_RECIPIENT_ID = "recipientId";

    /**
     * Field name constant for the business day of a nudge.
     */
    public static final String FIELD_DAY = "day";

    /**
     * Unique key of the nudges table on (organization_id, recipient_id, day):
     * the database guard of one nudge per recipient, organization and day.
     */
    public static final String NUDGE_UNIQUE_CONSTRAINT = "daily_update_nudges_organization_id_recipient_id_day_uk";

    /**
     * Separator between a sender's first and last name in the nudge push.
     */
    public static final String SENDER_NAME_SEPARATOR = " ";

    /**
     * Format of the posting deadline in the nudge push, 24-hour "10:30", the
     * way the team reads Istanbul time.
     */
    public static final DateTimeFormatter NUDGE_DEADLINE_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * Text of an agent's plain message of the day in the Updates channel, with the day as YYYY-MM-DD, the form of a
     * date without a time zone. A notice or reminder of the agent replies under the agent's daily update card of
     * that day; it replies in the thread of this plain message only while the agent has no card, such as when the
     * agent may not name the ticket on one, so a notice is never lost because of the card.
     */
    public static final String AGENT_DAY_MESSAGE = "Updates of %s";

    /**
     * Client nonce of an agent's plain message of the day: the agent's ID and the day, 47 characters, within the
     * chat's 64. The same agent and day give the same nonce, so the chat answers every later notice of that day with
     * the message it stored, and a concurrent notice cannot post a second one.
     */
    public static final String AGENT_DAY_MESSAGE_NONCE = "%s:%s";

    /**
     * Start of an agent's notice in the thread of its message of the day, before the notice's text: on the first
     * line the label and the people it names, and on the second what the notice is about, a ticket's key or
     * {@link #AGENT_DUTY_NOTICE_SUBJECT}, as in "Reviewer: @Ada @Alan" followed by "KZN-7: Plan v2 is waiting for
     * approval". The mentions lead, so nothing in the text, such as a code block left open, can hide them; the text
     * comes last, so only the text is cut to fit one chat message. Chat shows a ticket's key as a link for a reader
     * who may open the ticket.
     */
    public static final String AGENT_NOTICE_PEOPLE_AND_TICKET_LINES = "%s: %s\n%s: ";

    /**
     * Stands in for every {@link com.korur.oba.apps.chat.constant.ChatConstant#TOKEN_START} in an agent's
     * notice text and in the ticket key or other subject before it (U+2039, one character like the one it replaces),
     * so both read the same but start no chat token.
     */
    public static final String AGENT_NOTICE_SAFE_LESS_THAN_SIGN = "‹";

    /**
     * Ends the text of an agent's notice that was cut to fit one chat message.
     */
    public static final String AGENT_NOTICE_ELLIPSIS = "…";

    /**
     * Separator between the mentions of the people an agent's notice names.
     */
    public static final String AGENT_NOTICE_MENTION_SEPARATOR = " ";

    /**
     * Subject of an agent's notice about a duty run, in the place where a notice about a ticket has the ticket's key,
     * because a duty run has no ticket.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_SUBJECT = "Duty run";

    /**
     * Client nonce of an agent's notice about a duty run: the run's ID and a suffix, 45 characters, within the chat's
     * 64. The same run gives the same nonce, so the chat answers a repeated notice with the reply it stored and the
     * named person is mentioned once per run.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_NONCE = "%s:duty-run";

    /**
     * Focus of an agent's daily update card. A card is written from the agent's runs, not by a person, so its
     * focus says what its lines show.
     */
    public static final String AGENT_CARD_FOCUS = "The tickets I work on today; each line says where my work stands.";

    /**
     * Percentage of a ticket's line on an agent's card in each phase of the agent's work. The card writes it to
     * the ticket as a person's update writes theirs, so the ticket shows how far the agent's work is.
     */
    public static final Map<AgentWorkPhase, Integer> AGENT_PERCENTAGE_OF_PHASE = Map.ofEntries(
            Map.entry(AgentWorkPhase.NOT_STARTED, 0),
            Map.entry(AgentWorkPhase.PLANNING, 10),
            Map.entry(AgentWorkPhase.PLAN_WAITING, 25),
            Map.entry(AgentWorkPhase.BUILD_QUEUED, 35),
            Map.entry(AgentWorkPhase.BUILD_WAITING, 35),
            Map.entry(AgentWorkPhase.BUILDING, 50),
            Map.entry(AgentWorkPhase.PR_OPEN, 75),
            Map.entry(AgentWorkPhase.FIXING, 75),
            Map.entry(AgentWorkPhase.IN_REVIEW, 90),
            Map.entry(AgentWorkPhase.DONE, 100),
            Map.entry(AgentWorkPhase.BACK_TO_TODO, 0));

    /**
     * Note of a ticket's line on an agent's card in each phase of the agent's work, so a reader sees what the
     * agent does or waits for. Each fits the note limit of a line.
     */
    public static final Map<AgentWorkPhase, String> AGENT_NOTE_OF_PHASE = Map.ofEntries(
            Map.entry(AgentWorkPhase.NOT_STARTED, "Assigned; no plan run has started."),
            Map.entry(AgentWorkPhase.PLANNING, "Writing a plan."),
            Map.entry(AgentWorkPhase.PLAN_WAITING, "The plan waits for a decision."),
            Map.entry(AgentWorkPhase.BUILD_QUEUED, "The build of the approved plan is queued."),
            Map.entry(AgentWorkPhase.BUILD_WAITING, "The build waits for another ticket's build on the same files."),
            Map.entry(AgentWorkPhase.BUILDING, "Building the approved plan."),
            Map.entry(AgentWorkPhase.PR_OPEN, "The pull request is open; its checks run."),
            Map.entry(AgentWorkPhase.FIXING, "Fixing review comments or failed checks."),
            Map.entry(AgentWorkPhase.IN_REVIEW, "The pull request waits for a review."),
            Map.entry(AgentWorkPhase.DONE, "The pull request was merged."),
            Map.entry(AgentWorkPhase.BACK_TO_TODO, "My work stopped; the ticket is back in To Do."));

    /**
     * Key of the advisory lock that one agent's card writes, notices and reminder take for their transaction, with
     * the agent's ID. Several instances and the async executor can handle the same agent at once, and without the
     * lock two of them could each find no card and post two cards of one day.
     */
    public static final String AGENT_CARD_LOCK_KEY = "daily-update-agent-card:%s";

    /**
     * Client nonce of an agent's morning reminder: the agent's ID, the business day and a suffix, 56 characters,
     * within the chat's 64. Every instance runs the reminder job, and the same nonce makes the chat answer a
     * second run's reply with the first one's, so the card gets one reminder per day.
     */
    public static final String AGENT_REMINDER_NONCE = "%s:%s:reminder";

    /**
     * First line of an agent's morning reminder, above one block per ticket that waits for people.
     */
    public static final String AGENT_REMINDER_HEADER = "Still waiting for people this morning:";

    /**
     * Last line of a reminder whose blocks do not all fit in one chat message, with the number left out.
     */
    public static final String AGENT_REMINDER_TICKETS_LEFT_OUT = "And %d more.";

    /**
     * Separator between the header, the blocks and the last line of a reminder: an empty line, so each block
     * reads on its own.
     */
    public static final String AGENT_REMINDER_BLOCK_SEPARATOR = "\n\n";

    /**
     * Answer of an agent that kept a person's reply as input, with the person's mention and the ticket's key. It
     * never repeats the reply, so the thread shows the person's words only once, as they wrote them.
     */
    public static final String AGENT_INPUT_KEPT =
            "%s Kept for %s. My next plan of this ticket reads it; an approved plan and its build stay as they are.";

    /**
     * Answer of an agent that kept nothing because the reply names none of its tickets that the person can open.
     * A ticket the person cannot open gets this same answer, so the answer tells nothing about it.
     */
    public static final String AGENT_INPUT_NO_TICKET =
            "%s I kept nothing: name one of my tickets by its key, one that you can open.";

    /**
     * Answer of an agent that kept nothing because the reply names more than one of its tickets.
     */
    public static final String AGENT_INPUT_SEVERAL_TICKETS =
            "%s I kept nothing: this names more than one of my tickets. Reply again with one key.";

    /**
     * Client nonce of an agent's answer to a reply, with the reply's ID, 49 characters, within the chat's 64. A
     * second delivery of the same reply gets the first answer back from the chat instead of a second answer.
     */
    public static final String AGENT_INPUT_ANSWER_NONCE = "%s:input-answer";
}
