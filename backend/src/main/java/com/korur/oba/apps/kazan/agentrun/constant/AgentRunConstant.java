package com.korur.oba.apps.kazan.agentrun.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Constants for agent runs, plans, their pull requests and workflow versions:
 * the column lengths the tables allow.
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
}
