package com.korur.oba.apps.kazan.agentrun.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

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

    /**
     * The longest session URL a run stores, well above the URLs the vendor hands out.
     */
    public static final int MAX_SESSION_URL_LENGTH = 2000;

    /**
     * The longest failure detail a run stores.
     */
    public static final int MAX_FAILURE_DETAIL_LENGTH = 2000;

    /**
     * The longest plan text a plan version stores.
     */
    public static final int MAX_PLAN_CONTENT_LENGTH = 200_000;

    /**
     * The most paths or directory prefixes the file scope of one plan version names.
     */
    public static final int MAX_FILE_SCOPE_ENTRIES = 200;

    /**
     * The longest path a file scope entry names.
     */
    public static final int MAX_FILE_SCOPE_PATH_LENGTH = 500;

    /**
     * The longest pull request URL a build run reports.
     */
    public static final int MAX_PULL_REQUEST_URL_LENGTH = 300;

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
     * The unique constraint that allows one row per version number of a ticket's plan.
     */
    public static final String PLAN_VERSION_UNIQUE_CONSTRAINT = "ticket_agent_plans_ticket_id_version_number_uk";

    /**
     * The unique indexes of linked pull requests: one row per pull request, compared ignoring case, and
     * one OPEN pull request per ticket.
     */
    public static final Set<String> PULL_REQUEST_UNIQUE_CONSTRAINTS = Set.of(
            "ticket_agent_pull_requests_repository_full_name_number_uk",
            "ticket_agent_pull_requests_ticket_id_open_uk");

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
     * Separator of the directories in a path GitHub reports and of the
     * segments of a file scope path.
     */
    public static final String PATH_SEPARATOR = "/";

    /**
     * Top-level directory that is agent configuration, with every file in it:
     * the workflows and the repository's GitHub settings.
     */
    public static final String AGENT_CONFIG_ROOT_DIRECTORY = ".github";

    /**
     * Directories that are agent configuration at any depth, with every file in
     * them, in lower case.
     */
    public static final Set<String> AGENT_CONFIG_DIRECTORIES = Set.of(".agents", ".claude", ".kaya");

    /**
     * File names that are agent configuration in any directory, in lower case.
     */
    public static final Set<String> AGENT_CONFIG_FILE_NAMES = Set.of("agents.md", "claude.md", "claude.local.md",
            ".mcp.json");

    /**
     * The branch of a build run is this prefix and the ticket key in lower case, so a reviewer can tell
     * an agent's branch from a person's and every run of a ticket pushes to the same branch.
     */
    public static final String BRANCH_PREFIX = "claude/";

    /**
     * A pull request URL as GitHub builds it: owner, repository and number. The owner and repository
     * follow GitHub's character rules, so the parts can be passed to the GitHub API as they are.
     */
    public static final Pattern PULL_REQUEST_URL =
            Pattern.compile("^https://github\\.com/([A-Za-z0-9](?:-?[A-Za-z0-9]){0,38})/([A-Za-z0-9._-]{1,100})"
                    + "/pull/([1-9][0-9]{0,8})/?$");

    /**
     * The separator of a repository's "owner/name".
     */
    public static final String REPOSITORY_SEPARATOR = "/";

    /**
     * Path segments a file scope entry may not hold, because they point outside the named path.
     */
    public static final Set<String> FORBIDDEN_PATH_SEGMENTS = Set.of(".", "..");

    // ── States, kinds and ticket moves ──────────────────────────────────────

    /**
     * The states of an open run: it holds the ticket, and at most one run of a ticket is in one of them.
     */
    public static final List<AgentRunState> OPEN_STATES = List.of(AgentRunState.QUEUED, AgentRunState.RUNNING);

    /**
     * The one state a session's finish or fail ends a run from: a run that is still QUEUED was never
     * started by a session, and one that ended keeps its end.
     */
    public static final List<AgentRunState> RUNNING_STATES = List.of(AgentRunState.RUNNING);

    /**
     * The one state a lost fire ends a run from: claimed and fired, but not started by a session. A run
     * whose session started after the sweep read it is RUNNING and keeps running.
     */
    public static final List<AgentRunState> QUEUED_STATES = List.of(AgentRunState.QUEUED);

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

    /**
     * The end states a person may retry: a run that did not succeed. A run that succeeded has nothing
     * left to redo, and the loop queues its next step by itself.
     */
    public static final Set<AgentRunState> RETRYABLE_STATES =
            Set.of(AgentRunState.FAILED, AgentRunState.TIMED_OUT, AgentRunState.CANCELLED);

    // ── Field names ─────────────────────────────────────────────────────────

    public static final String FIELD_RUN_ID = "runId";
    public static final String FIELD_TICKET_ID = "ticketId";
    public static final String FIELD_BOARD_ID = "boardId";
    public static final String FIELD_STATE = "state";
    public static final String FIELD_PLAN_RUNS_PER_DAY = "planRunsPerDay";
    public static final String FIELD_KIND = "kind";
    public static final String FIELD_REPOSITORY = "repository";
    public static final String FIELD_PULL_REQUEST_URL = "pullRequestUrl";
    public static final String FIELD_BRANCH = "branch";
    public static final String FIELD_EXPECTED_BRANCH = "expectedBranch";
    public static final String FIELD_EXPECTED_REPOSITORY = "expectedRepository";
    public static final String FIELD_HEAD_REPOSITORY = "headRepository";
    public static final String FIELD_PATH = "path";
    public static final String FIELD_AGENT_USER_ID = "agentUserId";
    public static final String FIELD_MAX_BUSY_RUNS = "maxBusyRuns";
    public static final String FIELD_SESSION_ID = "sessionId";
    public static final String FIELD_SESSION_URL = "sessionUrl";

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

    /**
     * A person cancelled the run in the agent panel.
     */
    public static final String REASON_CANCELLED_BY_USER = "CANCELLED_BY_USER";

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

    /**
     * The name a run shows for a user whose profile holds no name. A user has no public handle, and the
     * email address is never shown, because the name reaches comments on public GitHub repositories.
     */
    public static final String UNNAMED_USER_DISPLAY_NAME = "Unnamed user";

    /**
     * The sign that marks a name part as an email address, which a run never shows as a name.
     */
    public static final String EMAIL_AT_SIGN = "@";

    /**
     * A plan version that waits for a person's decision: its number and a link to the ticket's agent
     * panel, built from the ticket key, so the comment links the page every reader of the ticket opens.
     */
    public static final String COMMENT_PLAN_WAITING = "Plan v%d is waiting for approval: [open the agent panel](/ticket/%s#agent-work)";

    /**
     * A ticket whose plan was rejected this many times is not planned again by itself: a person clarifies
     * the ticket and presses Start, so a plan that keeps missing stops spending sessions.
     */
    public static final int MAX_REJECTED_PLAN_VERSIONS = 3;
    public static final int MAX_DECISION_COMMENT_LENGTH = 10_000;
    public static final int MAX_SENT_REVIEW_COMMENTS = 100;
    public static final String LIST_SEPARATOR = ", ";
    public static final String FIELD_PLAN_ID = "planId";
    public static final String FIELD_VERSION_NUMBER = "versionNumber";
    public static final String FIELD_LATEST_VERSION_NUMBER = "latestVersionNumber";
    public static final String FIELD_COMMENT_KIND = "commentKind";
    public static final String FIELD_COMMENT_ID = "commentId";
    public static final String FIELD_WAITING_FOR_TICKET_ID = "waitingForTicketId";
    public static final String FIELD_FIX_RUNS = "fixRuns";
    public static final String COMMENT_BUILD_WAITS = "Build waits for %s: shared files %s";
    public static final String COMMENT_PLAN_REJECTED_TOO_OFTEN = "Plan v%d was rejected. The ticket has %d rejected "
            + "plan versions, so no new plan run is queued. Clarify the ticket, then press Start in the agent panel.";
    public static final String COMMENT_PLAN_RUN_CAP_REACHED = "Plan v%d was rejected. No new plan run is queued: the "
            + "ticket used its %d plan runs of the last 24 hours. Press Start in the agent panel later.";
    public static final String COMMENT_DECISION_NOT_QUEUED = "Plan v%d was %s, but no run was queued: the agent is no "
            + "longer assigned or cannot be started.";
}
