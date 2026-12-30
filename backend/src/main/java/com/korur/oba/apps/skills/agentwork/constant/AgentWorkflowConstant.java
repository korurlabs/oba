package com.korur.oba.apps.skills.agentwork.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.render.constant.RenderConstant;

/**
 * Constants for the loop workflows a run follows: their names, the workflow of each run kind, the file a
 * signed release delivers each one in, and the reason and ticket comment of a run whose repository's
 * release does not deliver it.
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
     * follow the fix workflow. DUTY has no entry, because each duty names its own workflow.
     */
    public static final Map<AgentRunKind, String> WORKFLOW_OF_KIND = Map.of(
            AgentRunKind.PLAN, WORKFLOW_PLAN,
            AgentRunKind.BUILD, WORKFLOW_BUILD,
            AgentRunKind.FIX, WORKFLOW_FIX,
            AgentRunKind.CI_FIX, WORKFLOW_FIX);

    /**
     * Extension of a workflow file. A release delivers a workflow at .agents/workflows/{name}.md.
     */
    public static final String WORKFLOW_FILE_EXTENSION = ".md";

    /**
     * The path in the repository at which a release delivers the workflow of each run kind. The brief names
     * it and the session reads the file there, which the signed delivery restores when a branch changed it.
     * DUTY has no entry, because each duty names its own workflow.
     */
    public static final Map<AgentRunKind, String> WORKFLOW_PATH_OF_KIND = Map.of(
            AgentRunKind.PLAN, RenderConstant.WORKFLOWS_FOLDER + WORKFLOW_PLAN + WORKFLOW_FILE_EXTENSION,
            AgentRunKind.BUILD, RenderConstant.WORKFLOWS_FOLDER + WORKFLOW_BUILD + WORKFLOW_FILE_EXTENSION,
            AgentRunKind.FIX, RenderConstant.WORKFLOWS_FOLDER + WORKFLOW_FIX + WORKFLOW_FILE_EXTENSION,
            AgentRunKind.CI_FIX, RenderConstant.WORKFLOWS_FOLDER + WORKFLOW_FIX + WORKFLOW_FILE_EXTENSION);

    /**
     * The path in the repository at which a release delivers the workflow of a duty: the workflow name the
     * duty holds.
     */
    public static final String DUTY_WORKFLOW_PATH_FORMAT =
            RenderConstant.WORKFLOWS_FOLDER + "%s" + WORKFLOW_FILE_EXTENSION;

    // ── Field names ─────────────────────────────────────────────────────────

    public static final String FIELD_WORKFLOW = "workflow";

    // ── Failure reason and ticket comment ───────────────────────────────────

    /**
     * The current signed release of the run's repository does not deliver the run's workflow, so the session
     * would have no workflow to follow.
     */
    public static final String REASON_WORKFLOW_NOT_PUBLISHED = "WORKFLOW_NOT_PUBLISHED";

    /**
     * A run that failed because its repository's current release does not deliver its workflow: the run
     * kind and the workflow's path.
     */
    public static final String COMMENT_WORKFLOW_NOT_PUBLISHED =
            "The %s run failed: the current release of its repository in the Agents app does not deliver %s. An"
                    + " ADMIN must add that file to a pack the repository uses and approve it in the Agents app, then"
                    + " retry the run.";
}
