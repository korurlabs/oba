package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * The GitHub list a review comment on a pull request comes from. Each list has IDs of its own, so a
 * comment is named by its kind and its ID together, never by its ID alone.
 */
public enum AgentReviewCommentKind {

    // A review as a whole, with the text written when it was submitted.
    REVIEW,

    // A comment on a file or line of the diff.
    REVIEW_COMMENT,

    // A comment in the pull request's conversation.
    ISSUE_COMMENT
}
