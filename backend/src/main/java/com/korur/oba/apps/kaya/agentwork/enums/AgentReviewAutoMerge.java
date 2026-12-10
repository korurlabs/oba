package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * What became of GitHub's auto-merge after the reviewer agent's review was posted. The review itself is posted in
 * every case; this only says whether GitHub will merge the pull request without a person.
 */
public enum AgentReviewAutoMerge {

    // GitHub turned on auto-merge for the approved head, so it merges the pull request once its rules pass.
    ENABLED,

    // Auto-merge was not asked for: the review asked for changes, or no agent run opened the pull request.
    NOT_REQUESTED,

    // GitHub did not turn on auto-merge; the review stays posted and a person merges the pull request.
    FAILED
}
