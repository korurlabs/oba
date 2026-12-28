package com.korur.oba.apps.kaya.agentwork.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Constants of the reviews of the reviewer agent: the request limits of its pull request reviews, the size limit of an
 * auto-merge, the configuration prefix, the notation of the review list, the fire texts that ask for a plan or a pull
 * request review, the credit line removed from an agent's pull request description, and the field names refusals carry.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentReviewConstant {

    private AgentReviewConstant() {
    }

    // ── Request limits ──────────────────────────────────────────────────────

    /**
     * Longest "owner/name" a review request may name.
     */
    public static final int MAX_REPOSITORY_LENGTH = 200;

    /**
     * Longest review text GitHub takes.
     */
    public static final int MAX_BODY_LENGTH = 65_536;

    /**
     * A full commit SHA as GitHub writes it: 40 lower-case hexadecimal characters.
     */
    public static final String HEAD_SHA_REGEX = "^[0-9a-f]{40}$";

    public static final String REPOSITORY_SIZE_MESSAGE =
            "Repository must be at most " + MAX_REPOSITORY_LENGTH + " characters";
    public static final String BODY_SIZE_MESSAGE = "Body must be at most " + MAX_BODY_LENGTH + " characters";

    // ── Auto-merge ──────────────────────────────────────────────────────────

    /**
     * Most added plus deleted lines, as GitHub counts them, an approved agent pull request may have to be handed to
     * GitHub's auto-merge in a repository without its own size check, see {@link #AUTO_MERGE_SIZE_CHECK_NAME}.
     *
     * The team keeps a pull request reviewable at 600 changed lines. A person's pull request may be larger, but an
     * agent's pull request merges without a person only when it is that small. A repository's own size check
     * decides when it has one, because it counts what the team counts: tests and generated files do not make a
     * change harder to review the way the code it ships does. Without that check only GitHub's count is known, and
     * it includes whitespace, tests and every other file, so it is stricter than the team's count.
     */
    public static final int AUTO_MERGE_MAX_CHANGED_LINES = 600;

    /**
     * Name of the check run of the repository's own size check: the job name of the workflow that fails a pull
     * request larger than the team keeps one reviewable, counting added plus deleted lines without tests, generated,
     * vendored and other excluded files.
     *
     * When the approved head carries runs of this check, they decide whether an agent's pull request is small
     * enough to merge without a person, instead of {@link #AUTO_MERGE_MAX_CHANGED_LINES}, unless the pull request
     * carries {@link #AUTO_MERGE_SIZE_OVERRIDE_LABEL}; GitHub's total stays bounded by
     * {@link #AUTO_MERGE_MAX_CHANGED_LINES_WITH_SIZE_CHECK}. Only runs GitHub Actions posted count.
     */
    public static final String AUTO_MERGE_SIZE_CHECK_NAME = "pr-size-limit";

    /**
     * Most added plus deleted lines, as GitHub counts them, an approved agent pull request may have to be handed to
     * GitHub's auto-merge when the repository's own size check passed it, see {@link #AUTO_MERGE_SIZE_CHECK_NAME}.
     *
     * The check counts what the team reviews, but the paths it leaves out match by folder name, so code in a folder
     * named like tests or fixtures counts nothing. A hard ceiling on GitHub's total keeps a large change with a
     * person whatever its folders are called.
     */
    public static final int AUTO_MERGE_MAX_CHANGED_LINES_WITH_SIZE_CHECK = 1500;

    /**
     * Label that lets the size check pass a larger pull request; an override is a person's call that a large change
     * may merge, so a person merges it.
     */
    public static final String AUTO_MERGE_SIZE_OVERRIDE_LABEL = "size/override";

    // ── Configuration ───────────────────────────────────────────────────────

    /**
     * Prefix of the agent review settings in application.properties.
     */
    public static final String PROPERTIES_PREFIX = "oba.kaya.agent-reviews";

    /** Ends the repository in a review list entry with a folder: no owner or repository name can hold it. */
    public static final String REPOSITORY_FOLDER_SEPARATOR = ":";
    /** A repository as "owner/name", by GitHub's character rules. It is meant to match a whole text. */
    public static final Pattern REPOSITORY_FULL_NAME =
            Pattern.compile("[A-Za-z0-9](?:-?[A-Za-z0-9]){0,38}/[A-Za-z0-9._-]{1,100}");
    /** Refusal of an entry with a folder that cannot be read; takes the entry. */
    public static final String FOLDER_ENTRY_INVALID = "The entry '%s' of " + PROPERTIES_PREFIX + ".repositories must be"
            + " \"owner/name:folder\", with a folder inside the repository such as \"apps/web\"";
    /** Refusal of an entry that is no repository while another entry names a folder; takes the entry. */
    public static final String ENTRY_BESIDE_FOLDER_INVALID = "The entry '%s' of " + PROPERTIES_PREFIX + ".repositories"
            + " must be \"owner/name\", because another entry names a folder. A comma separates entries, so a folder"
            + " name cannot hold one";
    /** Refusal of a repository that is listed more than once, with a folder at least once; takes the repository. */
    public static final String FOLDER_REPOSITORY_REPEATED = "The repository '%s' stands more than once in "
            + PROPERTIES_PREFIX + ".repositories, at least once with a folder. Keep one entry for it";

    // ── Plan review fire ────────────────────────────────────────────────────

    /**
     * Version of the plan review fire text format.
     */
    public static final int PLAN_REVIEW_FIRE_TEXT_VERSION = 1;

    /**
     * The kind a plan review fire text names, so the reviewer's routine tells it from a pull request review.
     */
    public static final String PLAN_REVIEW_FIRE_KIND = "PLAN_REVIEW";

    // ── Config change review fire ───────────────────────────────────────────

    /**
     * Format version of {@link com.korur.oba.apps.kaya.agentwork.dto.AgentChangeReviewFireText}.
     */
    public static final int CHANGE_REVIEW_FIRE_TEXT_VERSION = 1;

    /**
     * The kind a config change review fire text names, so the reviewer's routine tells it from a plan or a pull
     * request review.
     */
    public static final String CHANGE_REVIEW_FIRE_KIND = "CHANGE_REVIEW";

    // ── Pull request author ─────────────────────────────────────────────────

    /**
     * The values of GitHub's author_association that show the author has a history with the repository: its
     * owner, a member of the organization that owns it, a collaborator, or someone whose commits are already in
     * it. A first-time contributor, a placeholder account and an account with no relation to the repository are
     * left out.
     */
    public static final Set<String> ACCEPTED_AUTHOR_ASSOCIATIONS =
            Set.of("OWNER", "MEMBER", "COLLABORATOR", "CONTRIBUTOR");

    // ── Review link ─────────────────────────────────────────────────────────

    /**
     * Stands between a pull request's link and the id of a review in GitHub's link to that review. It builds the link
     * of a request for changes that GitHub answered without one, so every request keeps a link of its own.
     */
    public static final String REVIEW_LINK_FRAGMENT = "#pullrequestreview-";

    // ── Asking for a review ─────────────────────────────────────────────────

    /**
     * The pull_request actions that bring a head the reviewer agent has not reviewed yet: a new pull request, a
     * push, a reopened one and one that left draft. Every other action, such as closed or labeled, fires nothing.
     */
    public static final Set<String> PULL_REQUEST_REVIEW_ACTIONS =
            Set.of("opened", "synchronize", "ready_for_review", "reopened");

    /**
     * Format version of {@link com.korur.oba.apps.kaya.agentwork.dto.AgentPullRequestReviewFireText}.
     */
    public static final int PULL_REQUEST_REVIEW_FIRE_TEXT_VERSION = 1;

    /**
     * The kind a fire text names when it asks for the review of a pull request.
     */
    public static final String PULL_REQUEST_REVIEW_FIRE_KIND = "PR_REVIEW";

    /**
     * How long after a push an open code quality warning is not reported yet: the review thread of the previous
     * commit stays unresolved until GitHub has analysed the new one, which takes several minutes.
     */
    public static final Duration CODE_QUALITY_WARNING_WAIT = Duration.ofMinutes(15);

    // ── Merge retry ─────────────────────────────────────────────────────────

    /**
     * How long a pull request has to be stuck outside the merge queue before auto-merge is turned off and on, and
     * the time an attempt has to store its end.
     */
    public static final Duration MERGE_RETRY_WAIT = Duration.ofMinutes(5);

    /**
     * Attempts on one head, after which it is left to a person.
     */
    public static final int MERGE_RETRY_LIMIT = 3;

    // ── Credit in a pull request description ────────────────────────────────

    /**
     * The credit line that the hosted environment of the agents' cloud sessions appends, under a "---" separator line,
     * to every pull request description a session sends to GitHub, an edit included. The repository forbids crediting
     * a tool in a description, and the session cannot take the line out itself, because its own edit gets it again.
     */
    public static final String HOSTED_CREDIT_LINE = "_Generated by [Claude Code](https://claude.ai/code)_";

    /**
     * The line that stands right above {@link #HOSTED_CREDIT_LINE} when the hosted environment appends it, after the
     * blank lines that end the description's own text.
     */
    public static final String HOSTED_CREDIT_SEPARATOR = "---";

    // ── Error field names ───────────────────────────────────────────────────

    public static final String FIELD_REPOSITORY = "repository";
    public static final String FIELD_STATE = "state";
    public static final String FIELD_HEAD_SHA = "headSha";
    public static final String FIELD_CURRENT_HEAD_SHA = "currentHeadSha";
}
