package com.korur.oba.apps.skills.agentwork.enums;

/**
 * Purpose:
 * How a run of a standing duty failed, so the person named for the duty reads what happened to it.
 *
 * Bigger picture:
 * The run's state alone does not tell: a run that never started also ends as {@link AgentRunState#FAILED}. A
 * cancelled run is no failure and has no value here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public enum AgentDutyRunFailure {

    // The agent's session reported that the run failed.
    FAILED,

    // No finish arrived before the run's deadline.
    TIMED_OUT,

    // The run ended before a session worked on it. Its fires were used up without a start, its fire was refused as
    // unauthorized or was skipped, or its duty's workflow was not usable. That workflow must be in the newest release
    // of the duty's own repository, which must be ACTIVE and on github.com.
    NEVER_STARTED
}
