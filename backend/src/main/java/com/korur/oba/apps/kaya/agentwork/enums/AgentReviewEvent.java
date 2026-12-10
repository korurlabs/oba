package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * What a review of the reviewer agent does to a pull request. The names are GitHub's review events, so the
 * value is sent to GitHub as it is.
 */
public enum AgentReviewEvent {

    // Approves the pull request; counts toward the merge rule.
    APPROVE,

    // Asks for changes; blocks the merge until the reviewer approves or the review is dismissed.
    REQUEST_CHANGES,

    // Leaves the review text without a verdict.
    COMMENT
}
