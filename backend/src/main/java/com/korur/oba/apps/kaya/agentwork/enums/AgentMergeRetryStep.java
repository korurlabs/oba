package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * Purpose:
 * What the sweep does next about an approved pull request that may be stuck outside the merge queue.
 *
 * Bigger picture:
 * GitHub can keep a mergeable pull request with auto-merge on out of the queue until auto-merge is turned off and on.
 * The step is chosen from the stored state and one read of GitHub.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
public enum AgentMergeRetryStep {

    // Nothing to do or to store.
    NONE,

    // An attempt without a stored end left auto-merge on or the pull request queued, so it is closed.
    CLOSE_ATTEMPT,

    // An attempt without a stored end left auto-merge off, so a person is told.
    REPORT_LOST_ATTEMPT,

    // The head is no longer stuck, so the wait starts again at the next sighting.
    FORGET_SIGHTING,

    // The head is seen stuck for the first time, so the wait starts.
    RECORD_SIGHTING,

    // The head is still stuck after the last allowed attempt, so a person is told.
    REPORT_LIMIT,

    // Auto-merge is turned off and on again.
    ATTEMPT
}
