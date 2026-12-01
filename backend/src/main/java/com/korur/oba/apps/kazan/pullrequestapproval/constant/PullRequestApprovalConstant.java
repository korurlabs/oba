package com.korur.oba.apps.kazan.pullrequestapproval.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Constants for pull request approvals: field names, request limits and the
 * configuration prefix.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestApprovalConstant {

    private PullRequestApprovalConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Field names ─────────────────────────────────────────────────────────

    /**
     * Field name constant for the organization ID.
     */
    public static final String FIELD_ORGANIZATION_ID = "organizationId";

    /**
     * Field name constant for the repository as "owner/name".
     */
    public static final String FIELD_REPOSITORY = "repository";

    /**
     * Field name constant for the pull request number.
     */
    public static final String FIELD_NUMBER = "number";

    /**
     * Field name constant for the head commit SHA a request names.
     */
    public static final String FIELD_HEAD_SHA = "headSha";

    /**
     * Field name constant for the pull request's head commit SHA on GitHub.
     */
    public static final String FIELD_CURRENT_HEAD_SHA = "currentHeadSha";

    /**
     * Field name constant for the SHA of a commit whose author has no GitHub login.
     */
    public static final String FIELD_COMMIT_SHA = "commitSha";

    /**
     * Field name constant for the most commits GitHub lists for a pull request.
     */
    public static final String FIELD_COMMIT_LIMIT = "commitLimit";

    /**
     * Field name constant for the reason of a refusal.
     */
    public static final String FIELD_REASON = "reason";

    // ── Request limits ──────────────────────────────────────────────────────

    /**
     * Longest repository name a request may give, the column's length.
     */
    public static final int MAX_REPOSITORY_LENGTH = 200;

    /**
     * A full commit SHA as GitHub writes it: 40 lower-case hexadecimal characters.
     */
    public static final String HEAD_SHA_REGEX = "^[0-9a-f]{40}$";

    // ── Constraints ─────────────────────────────────────────────────────────

    /**
     * Unique constraint of one approval per pull request and head commit.
     */
    public static final String APPROVAL_UNIQUE_CONSTRAINT = "pull_request_approvals_repository_pr_number_head_sha_uk";

    // ── GitHub actions ──────────────────────────────────────────────────────

    /**
     * The pull_request action of a delivery that opened a pull request.
     */
    public static final String ACTION_OPENED = "opened";

    /**
     * The pull_request action of a delivery that pushed to an open pull request.
     */
    public static final String ACTION_SYNCHRONIZE = "synchronize";

    // ── Configuration ───────────────────────────────────────────────────────

    /**
     * Prefix of the approval settings in application.properties.
     */
    public static final String PROPERTIES_PREFIX = "oba.kazan.pull-request-approvals";
}
