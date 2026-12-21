package com.korur.oba.apps.kaya.review.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages of the refusals the review validator throws.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ReviewExceptionLogConstant {

    private ReviewExceptionLogConstant() {
    }

    public static final String NOT_IN_REVIEW = "Version {} is {}, not in review; decision by user {} refused";
    public static final String SUBMISSION_NOT_READ = "Reviewer agent {} decided on the submit at {} of version {}, whose current submit is at {}; refused";
    public static final String AGENT_REFUSED = "Reviewer agent {} may not decide version {}: {}";
    public static final String AGENT_DECISION_NOT_ALLOWED = "Reviewer agent {} sent {} on version {}; only APPROVE or REJECT is taken";
    public static final String AGENT_REJECT_WITHOUT_COMMENT = "Reviewer agent {} sent REJECT on version {} without a comment";
}
