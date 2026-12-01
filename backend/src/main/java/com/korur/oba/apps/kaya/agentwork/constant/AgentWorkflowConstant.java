package com.korur.oba.apps.kaya.agentwork.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;

/**
 * Constants for the loop workflows a run follows: their names, the workflow of each run kind, the file a
 * pack delivers each one in, and the reason and ticket comment of a run whose workflow no pack serves.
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
     * The workflow each run kind follows. A CI fix works on the same pull request as a review fix, so both
     * follow the fix workflow.
     */
    public static final Map<AgentRunKind, String> WORKFLOW_OF_KIND = Map.of(
            AgentRunKind.PLAN, WORKFLOW_PLAN,
            AgentRunKind.BUILD, WORKFLOW_BUILD,
            AgentRunKind.FIX, WORKFLOW_FIX,
            AgentRunKind.CI_FIX, WORKFLOW_FIX);

    /**
     * Extension of a workflow file. A pack delivers a workflow at .agents/workflows/{name}.md and Kaya stores
     * its path relative to that folder, so the workflow named agent-run-plan is stored as agent-run-plan.md.
     */
    public static final String WORKFLOW_FILE_EXTENSION = ".md";

    // ── Field names ─────────────────────────────────────────────────────────

    public static final String FIELD_WORKFLOW = "workflow";

    // ── Failure reason and ticket comment ───────────────────────────────────

    /**
     * No required pack of the organization delivers the run's workflow, so there is no text to serve.
     */
    public static final String REASON_WORKFLOW_NOT_PUBLISHED = "WORKFLOW_NOT_PUBLISHED";

    /**
     * A run that failed because no required pack delivers its workflow: the run kind, the workflow name and
     * its file.
     */
    public static final String COMMENT_WORKFLOW_NOT_PUBLISHED =
            "The %s run failed: no required pack of the organization delivers the workflow %s at"
                    + " .agents/workflows/%s. An ADMIN must add it to a required pack in Kaya, then retry the run.";
}
