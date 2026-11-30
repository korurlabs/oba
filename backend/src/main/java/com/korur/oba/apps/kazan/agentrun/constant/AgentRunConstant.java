package com.korur.oba.apps.kazan.agentrun.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;

/**
 * Constants for agent runs, plans, their pull requests and workflow versions:
 * the column lengths the tables allow, the agent configuration paths of a pull
 * request, the field names of error values, the failure reasons a run records
 * and the comments it writes on its ticket.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunConstant {

    private AgentRunConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Column lengths ──────────────────────────────────────────────────────

    /**
     * Longest repository name, as "owner/name".
     */
    public static final int MAX_REPOSITORY_LENGTH = 200;

    /**
     * Longest session ID an agent's session reports when it starts a run.
     */
    public static final int MAX_SESSION_ID_LENGTH = 200;

    /**
     * Longest failure reason code a run records.
     */
    public static final int MAX_FAILURE_REASON_LENGTH = 64;

    /**
     * Longest head branch name of a pull request.
     */
    public static final int MAX_HEAD_BRANCH_LENGTH = 255;

    /**
     * Longest GitHub login stored for a pull request's author.
     */
    public static final int MAX_AUTHOR_LOGIN_LENGTH = 100;

    /**
     * Longest workflow name.
     */
    public static final int MAX_WORKFLOW_NAME_LENGTH = 64;

    /**
     * A SHA-256 digest as 64 hexadecimal characters.
     */
    public static final int SHA256_LENGTH = 64;

    /**
     * A full git commit SHA as 40 hexadecimal characters.
     */
    public static final int COMMIT_SHA_LENGTH = 40;

    // ── Configuration ───────────────────────────────────────────────────────

    /**
     * Prefix of the agent run settings in application.properties.
     */
    public static final String PROPERTIES_PREFIX = "oba.kazan.agent-runs";

    // ── Constraints ─────────────────────────────────────────────────────────

    /**
     * The partial unique index that allows one QUEUED or RUNNING run per ticket.
     */
    public static final String OPEN_RUN_UNIQUE_CONSTRAINT = "ticket_agent_runs_ticket_id_active_uk";

    /**
     * Key prefix of the advisory lock that serialises the fires of one agent.
     */
    public static final String FIRE_LOCK_KEY_PREFIX = "kazan-agent-run-fire:";

    /**
     * Version of the fire text format.
     */
    public static final int FIRE_TEXT_VERSION = 1;

    // ── Agent configuration paths ───────────────────────────────────────────

    /**
     * Separator of the directories in a path GitHub reports.
     */
    public static final String PATH_SEPARATOR = "/";

    /**
     * Top-level directory whose every file is agent configuration: the
     * workflows and the repository's GitHub settings.
     */
    public static final String AGENT_CONFIG_ROOT_DIRECTORY = ".github";

    /**
     * Directories whose files are agent configuration at any depth, in lower case.
     */
    public static final Set<String> AGENT_CONFIG_DIRECTORIES = Set.of(".agents", ".claude", ".kaya");

    /**
     * File names that are agent configuration in any directory, in lower case.
     */
    public static final Set<String> AGENT_CONFIG_FILE_NAMES = Set.of("agents.md", "claude.md", "claude.local.md",
            ".mcp.json");

    // ── States, kinds and ticket moves ──────────────────────────────────────

    /**
     * The states of an open run: it holds the ticket, and at most one run of a ticket is in one of them.
     */
    public static final List<AgentRunState> OPEN_STATES = List.of(AgentRunState.QUEUED, AgentRunState.RUNNING);

    /**
     * The order in which an agent's queued runs are fired: work on an open pull request first, so a
     * reviewer waits as little as possible, then the build of an approved plan, then new plans.
     */
    public static final List<AgentRunKind> FIRE_ORDER =
            List.of(AgentRunKind.CI_FIX, AgentRunKind.FIX, AgentRunKind.BUILD, AgentRunKind.PLAN);

    /**
     * The statuses a plan or build run moves its ticket out of, to IN_PROGRESS, when it starts.
     */
    public static final Set<TicketStatus> STATUSES_LEFT_ON_START = Set.of(TicketStatus.TODO);

    /**
     * The statuses a fix run moves its ticket out of, to IN_PROGRESS, when it starts: a fix works on a
     * pull request that is usually in review.
     */
    public static final Set<TicketStatus> STATUSES_LEFT_ON_FIX_START = Set.of(TicketStatus.TODO, TicketStatus.IN_REVIEW);

    /**
     * The statuses a failed run moves its ticket out of, back to TODO. A ticket a person moved elsewhere,
     * DONE above all, stays where they put it.
     */
    public static final Set<TicketStatus> STATUSES_RESET_ON_FAILURE =
            Set.of(TicketStatus.IN_PROGRESS, TicketStatus.IN_REVIEW);

    /**
     * The shortest wait a refusal over the plan run cap names, so a client never retries at once.
     */
    public static final Duration MIN_RETRY_AFTER = Duration.ofSeconds(1);

    // ── Field names ─────────────────────────────────────────────────────────

    public static final String FIELD_RUN_ID = "runId";
    public static final String FIELD_TICKET_ID = "ticketId";
    public static final String FIELD_STATE = "state";
    public static final String FIELD_PLAN_RUNS_PER_DAY = "planRunsPerDay";

    // ── Failure and cancel reasons ──────────────────────────────────────────

    /**
     * The vendor refused the routine secret.
     */
    public static final String REASON_FIRE_UNAUTHORIZED = "FIRE_UNAUTHORIZED";

    /**
     * The run could not be fired: its agent or the agent's owner no longer qualifies.
     */
    public static final String REASON_FIRE_SKIPPED = "FIRE_SKIPPED";

    /**
     * A person removed the agent from the ticket's assignees.
     */
    public static final String REASON_AGENT_UNASSIGNED = "AGENT_UNASSIGNED";

    /**
     * A person moved the ticket to DONE.
     */
    public static final String REASON_TICKET_DONE = "TICKET_DONE";

    /**
     * The ticket was deleted.
     */
    public static final String REASON_TICKET_DELETED = "TICKET_DELETED";

    /**
     * The run started on a ticket that is gone, DONE or no longer assigned to its agent.
     */
    public static final String REASON_TICKET_CLOSED = "TICKET_CLOSED";

    // ── Ticket comments, written in the agent's name ────────────────────────

    /**
     * A run that ended as FAILED: the run kind, the reason and the session URL, or "none".
     */
    public static final String COMMENT_RUN_FAILED = "The %s run failed: %s. Session: %s";

    /**
     * A run whose fire the vendor refused for the secret.
     */
    public static final String COMMENT_FIRE_UNAUTHORIZED =
            "The %s run failed: the routine refused its secret. An ADMIN must rotate the routine secret of this agent.";

    /**
     * A run that could not be fired because its agent or the agent's owner no longer qualifies.
     */
    public static final String COMMENT_FIRE_SKIPPED =
            "The %s run failed: the agent cannot be started. It needs a routine and an ACTIVE owner who is a person and"
                    + " an ACTIVE member of the organization.";

    /**
     * The text for a session URL a run does not have.
     */
    public static final String NO_SESSION_URL = "none";
}
