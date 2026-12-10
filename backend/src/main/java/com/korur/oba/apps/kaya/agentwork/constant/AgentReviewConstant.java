package com.korur.oba.apps.kaya.agentwork.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal

/**
 * Constants of the reviews of the reviewer agent: the request limits of its pull request reviews, the configuration
 * prefix, the plan review fire text and the field names refusals carry.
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

    // ── Configuration ───────────────────────────────────────────────────────

    /**
     * Prefix of the agent review settings in application.properties.
     */
    public static final String PROPERTIES_PREFIX = "oba.kaya.agent-reviews";

    // ── Plan review fire ────────────────────────────────────────────────────

    /**
     * Version of the plan review fire text format.
     */
    public static final int PLAN_REVIEW_FIRE_TEXT_VERSION = 1;

    /**
     * The kind a plan review fire text names, so the reviewer's routine tells it from a pull request review.
     */
    public static final String PLAN_REVIEW_FIRE_KIND = "PLAN_REVIEW";

    // ── Pull request author ─────────────────────────────────────────────────

    /**
     * The values of GitHub's author_association that show the author has a history with the repository: its
     * owner, a member of the organization that owns it, a collaborator, or someone whose commits are already in
     * it. A first-time contributor, a placeholder account and an account with no relation to the repository are
     * left out.
     */
    public static final Set<String> ACCEPTED_AUTHOR_ASSOCIATIONS =
            Set.of("OWNER", "MEMBER", "COLLABORATOR", "CONTRIBUTOR");

    // ── Error field names ───────────────────────────────────────────────────

    public static final String FIELD_REPOSITORY = "repository";
    public static final String FIELD_STATE = "state";
    public static final String FIELD_HEAD_SHA = "headSha";
    public static final String FIELD_CURRENT_HEAD_SHA = "currentHeadSha";
}
