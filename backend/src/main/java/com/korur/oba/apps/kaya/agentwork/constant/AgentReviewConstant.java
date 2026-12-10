package com.korur.oba.apps.kaya.agentwork.constant;

/**
 * Constants of the reviews the reviewer agent posts on pull requests: the request limits, the configuration
 * prefix and the field names refusals carry.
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

    // ── Error field names ───────────────────────────────────────────────────

    public static final String FIELD_REPOSITORY = "repository";
    public static final String FIELD_STATE = "state";
    public static final String FIELD_HEAD_SHA = "headSha";
    public static final String FIELD_CURRENT_HEAD_SHA = "currentHeadSha";
}
