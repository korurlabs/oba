package com.korur.oba.connect.github.constant.client;

/**
 * Log messages of the reviewer account's GitHub client. No message carries the token or a review's text.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubReviewerClientLogConstant {

    private GithubReviewerClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CALL_REFUSED_NOT_CONFIGURED =
            "GitHub review refused: the oba.integrations.github-reviewer.token key is blank. Repository: {}, "
                    + "Number: {}";
    public static final String CALL_FAILED_STATUS =
            "GitHub reviewer call failed. Repository: {}, Number: {}, Status: {}";
    public static final String CALL_FAILED_IO =
            "GitHub reviewer call failed without an answer. Repository: {}, Number: {}";
    public static final String REVIEW_RESPONSE_INCOMPLETE =
            "GitHub answered the review request without an ID. Repository: {}, Number: {}, Head: {}";
    public static final String REVIEW_CREATED = "Posted the review {} with event {} on {} of pull request {} in {}";
}
