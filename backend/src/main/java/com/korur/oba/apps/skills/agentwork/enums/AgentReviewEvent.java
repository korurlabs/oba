package com.korur.oba.apps.skills.agentwork.enums;

/**
 * The verdict a review of the reviewer agent gives on a pull request. The names are GitHub's review events, so the
 * value is sent to GitHub as it is.
 *
 * Every agent review is a verdict, so there are only two. GitHub's third event, COMMENT, decides nothing and leaves
 * the pull request in between; when the reviewer agent cannot judge a change, it posts nothing.
 */
public enum AgentReviewEvent {

    // Approves the pull request; counts toward the merge rule.
    APPROVE,

    // Asks for changes; blocks the merge until the reviewer approves or the review is dismissed.
    REQUEST_CHANGES
}
