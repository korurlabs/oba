package com.korur.oba.apps.kazan.agentrun.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;

/**
 * Constants for the loop workflows a run follows: their names, the workflow of each run kind, the limits of a
 * published version, and the reason and ticket comment of a run whose workflow has no published version.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkflowConstant {

    private AgentWorkflowConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Workflows ───────────────────────────────────────────────────────────

    public static final String WORKFLOW_PLAN = "agent-run-plan";
    public static final String WORKFLOW_BUILD = "agent-run-build";
    public static final String WORKFLOW_FIX = "agent-run-fix";

    /**
     * The names a version can be published under, the same list the table's check constraint holds.
     */
    public static final String WORKFLOW_NAME_REGEX = "^(agent-run-plan|agent-run-build|agent-run-fix)$";

    /**
     * The workflow each run kind follows. A CI fix works on the same pull request as a review fix, so both
     * follow the fix workflow.
     */
    public static final Map<AgentRunKind, String> WORKFLOW_OF_KIND = Map.of(
            AgentRunKind.PLAN, WORKFLOW_PLAN,
            AgentRunKind.BUILD, WORKFLOW_BUILD,
            AgentRunKind.FIX, WORKFLOW_FIX,
            AgentRunKind.CI_FIX, WORKFLOW_FIX);

    // ── Published versions ──────────────────────────────────────────────────

    /**
     * Longest workflow text, in characters.
     */
    public static final int MAX_CONTENT_LENGTH = 100_000;

    /**
     * A full commit SHA of the source repository, as git prints it: 40 lower-case hexadecimal characters.
     */
    public static final String SOURCE_COMMIT_REGEX = "^[0-9a-f]{40}$";

    /**
     * Key prefix of the advisory lock that serialises the publishes of one workflow of one organization.
     */
    public static final String PUBLISH_LOCK_KEY_PREFIX = "kazan-agent-workflow-publish:";

    /**
     * Separator between the organization and the workflow name in the publish lock key.
     */
    public static final String LOCK_KEY_SEPARATOR = ":";

    // ── Field names ─────────────────────────────────────────────────────────

    public static final String FIELD_WORKFLOW = "workflow";

    // ── Failure reason and ticket comment ───────────────────────────────────

    /**
     * The run's workflow has no published version in the organization, so there is no text to serve.
     */
    public static final String REASON_WORKFLOW_NOT_PUBLISHED = "WORKFLOW_NOT_PUBLISHED";

    /**
     * A run that failed because its workflow has no published version: the run kind and the workflow name.
     */
    public static final String COMMENT_WORKFLOW_NOT_PUBLISHED =
            "The %s run failed: the workflow %s has no published version. An ADMIN must publish it, then retry"
                    + " the run.";
}
