package com.korur.oba.apps.kaya.agentwork.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Constants for the loop on a pull request an agent run opened: the GitHub actions and states it
 * reads, the marker of the agent's own comments, the reasons a run records and the comments Kaya
 * writes on the ticket in the agent's name.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentPullRequestConstant {

    private AgentPullRequestConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Column lengths ──────────────────────────────────────────────────────

    /**
     * Longest GitHub delivery ID stored.
     */
    public static final int MAX_DELIVERY_ID_LENGTH = 64;

    /**
     * Longest GitHub event name stored.
     */
    public static final int MAX_EVENT_LENGTH = 64;

    // ── Configuration ───────────────────────────────────────────────────────

    /**
     * Prefix of the pull request loop settings in application.properties.
     */
    public static final String PROPERTIES_PREFIX = "oba.kaya.agent-pull-requests";

    /**
     * How often the sweeper runs, as a Spring duration.
     */
    public static final String SWEEP_INTERVAL = "PT5M";

    // ── GitHub actions, states and conclusions ──────────────────────────────

    public static final String ACTION_OPENED = "opened";
    public static final String ACTION_SYNCHRONIZE = "synchronize";
    public static final String ACTION_CLOSED = "closed";
    public static final String ACTION_SUBMITTED = "submitted";
    public static final String ACTION_CREATED = "created";
    public static final String ACTION_COMPLETED = "completed";

    /**
     * The account type GitHub gives an App or other bot author.
     */
    public static final String AUTHOR_TYPE_BOT = "Bot";

    /**
     * The review state of a review that asks for changes. The webhook writes it in lower case and
     * the REST API in upper case, so it is compared ignoring case.
     */
    public static final String REVIEW_STATE_CHANGES_REQUESTED = "changes_requested";

    /**
     * The status of a workflow run that has finished.
     */
    public static final String WORKFLOW_STATUS_COMPLETED = "completed";

    /**
     * The conclusions of a finished workflow run that let CI pass. Every other conclusion of a
     * finished run fails CI, so a run that needs a person or that GitHub could not start never
     * counts as green.
     */
    public static final Set<String> PASSING_WORKFLOW_CONCLUSIONS = Set.of("success", "skipped", "neutral");

    /**
     * The start of the marker every comment of an agent's run carries, followed by the agent's user
     * ID. A marked comment never counts as review for the agent, whatever its author.
     */
    public static final String AGENT_MARKER = "<!-- kaya-agent:";

    // ── Ticket moves ────────────────────────────────────────────────────────

    /**
     * The statuses a green or unrun CI moves the ticket out of, to IN_REVIEW. A ticket a person
     * moved to DONE stays there.
     */
    public static final Set<AgentTicketStage> STATUSES_LEFT_FOR_REVIEW = Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_PROGRESS);

    /**
     * The statuses a pull request closed without a merge, or a round cap, moves the ticket out of,
     * back to TODO.
     */
    public static final Set<AgentTicketStage> STATUSES_RESET_TO_TODO =
            Set.of(AgentTicketStage.IN_PROGRESS, AgentTicketStage.IN_REVIEW);

    // ── Reasons ─────────────────────────────────────────────────────────────

    /**
     * The pull request was closed without a merge while the run was open.
     */
    public static final String REASON_PULL_REQUEST_CLOSED = "PULL_REQUEST_CLOSED";

    /**
     * The routine was fired twice and no session started the run.
     */
    public static final String REASON_FIRE_LOST = "FIRE_LOST";

    /**
     * The pull request's head moved before the fix run fired, and the new head changes agent
     * configuration or its files could not be read, so the run is held on the pull request instead.
     */
    public static final String REASON_HELD_BEFORE_FIRE = "HELD_BEFORE_FIRE";

    /**
     * The pull request merged or closed before the fix run fired, so no open pull request is left for the
     * run to build on.
     */
    public static final String REASON_PULL_REQUEST_ENDED = "PULL_REQUEST_ENDED";

    /**
     * The run did not finish before its deadline.
     */
    public static final String REASON_DEADLINE_PASSED = "DEADLINE_PASSED";

    // ── Field names and actions ─────────────────────────────────────────────

    public static final String FIELD_TICKET_ID = AgentRunConstant.FIELD_TICKET_ID;
    public static final String FIELD_HELD_HEAD_SHA = "heldHeadSha";
    public static final String FIELD_HELD_PATHS = "heldPaths";

    /**
     * The action an agent caller is refused when it tries to release a held run.
     */
    public static final String ACTION_AGENT_RUN_RELEASE = "AGENT_RUN_RELEASE";

    /**
     * The most counting comments one "Send review to agent" may name, so one FIX run's brief stays a size a
     * session reads in full.
     */
    public static final int MAX_SENT_REVIEW_COMMENTS = 100;

    /**
     * A full commit SHA as GitHub names a pull request's head: 40 hexadecimal characters. The loop compares
     * heads without regard to case, so both cases are accepted.
     */
    public static final String HEAD_SHA_REGEX = "^[0-9a-fA-F]{40}$";

    // ── Ticket comments, written in the agent's name ────────────────────────

    /**
     * Every workflow run on the head passed.
     */
    public static final String COMMENT_CI_GREEN = "PR #%d is ready for review; CI is green.";

    /**
     * No workflow run started on the head within the wait: the pull request number and the wait in
     * minutes.
     */
    public static final String COMMENT_CI_NOT_RUN =
            "PR #%d is ready for review; CI did not run: no workflow run started on the head within %d minutes.";

    /**
     * CI failed and the fix rounds are used up: the round count and the pull request number.
     */
    public static final String COMMENT_CI_ROUNDS_USED =
            "CI still fails after %d fix rounds on PR #%d. No further CI fix starts until a person retries it.";

    /**
     * The review fix runs are used up: the pull request number and the count.
     */
    public static final String COMMENT_FIX_RUNS_USED =
            "PR #%d had %d fix runs; no further fix run starts. A person takes over the review.";

    /**
     * A run held because the pull request changes agent configuration: the run kind, the pull
     * request number, the held commit ({@link #HELD_ON_COMMIT} or {@link #HELD_ON_UNREAD_HEAD}) and the
     * paths.
     */
    public static final String COMMENT_HELD_AGENT_CONFIG =
            "The %s run for PR #%d is held on %s: the pull request changes agent configuration: %s. A member must"
                    + " read the diff and retry the run to release it.";

    /**
     * A run held because the changed files could not be read in full: the run kind, the pull request
     * number and the held commit ({@link #HELD_ON_COMMIT} or {@link #HELD_ON_UNREAD_HEAD}).
     */
    public static final String COMMENT_HELD_FILES_UNREADABLE =
            "The %s run for PR #%d is held on %s: the changed files of the pull request could not be read in full. A"
                    + " member must read the diff and retry the run to release it.";

    /**
     * The held commit in a hold comment: its full SHA, so the member reads the diff of exactly the
     * commit a release lets through.
     */
    public static final String HELD_ON_COMMIT = "commit %s";

    /**
     * The held commit in a hold comment when GitHub named no head.
     */
    public static final String HELD_ON_UNREAD_HEAD = "a head that could not be read";

    /**
     * The pull request was merged.
     */
    public static final String COMMENT_MERGED = "PR #%d was merged.";

    /**
     * The pull request was closed without a merge.
     */
    public static final String COMMENT_CLOSED = "PR #%d was closed without a merge; the ticket is back in TODO.";

    /**
     * Two fires started no session: the run kind, the fire count and the session URL.
     */
    public static final String COMMENT_FIRE_LOST =
            "The %s run failed: the routine was fired %d times and no session started the run. Check the routine of"
                    + " this agent. Session: %s";

    /**
     * A running run passed its deadline: the run kind and the session URL.
     */
    public static final String COMMENT_TIMED_OUT = "The %s run timed out: no finish before the deadline. Session: %s";

    /**
     * The separator between the paths named in a hold comment.
     */
    public static final String PATH_LIST_SEPARATOR = ", ";
}
