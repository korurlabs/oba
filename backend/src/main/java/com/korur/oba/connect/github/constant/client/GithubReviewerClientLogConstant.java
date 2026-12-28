package com.korur.oba.connect.github.constant.client;

/**
 * Log messages of the reviewer account's GitHub client. No message carries the token or a review's text.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubReviewerClientLogConstant {

    private GithubReviewerClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CALL_FAILED_STATUS =
            "GitHub reviewer call failed. Repository: {}, Number: {}, Status: {}";
    public static final String CALL_FAILED_IO =
            "GitHub reviewer call failed without an answer. Repository: {}, Number: {}";
    public static final String REVIEW_CREATED = "Posted the review {} with event {} on {} of pull request {} in {}";
    public static final String AUTO_MERGE_ENABLED = "Turned on auto-merge of pull request {} in {} at head {}";
    public static final String AUTO_MERGE_READING = "Reading the auto-merge of pull request {} in {}";
    public static final String AUTO_MERGE_READ = "Read the auto-merge of pull request {} in {}: on={}";
    public static final String AUTO_MERGE_DISABLING = "Turning off auto-merge of pull request {} in {}";
    public static final String AUTO_MERGE_DISABLED = "Turned off auto-merge of pull request {} in {}";
    public static final String MERGE_STATE_READING = "Reading the merge state of pull request {} in {}";
    public static final String MERGE_STATE_READ = "Read the merge state of pull request {} in {}: "
            + "unresolved threads={}, started by a bot={}, code quality warning open={}, merge state={}, "
            + "auto-merge on={}, in merge queue={}";
    public static final String MERGE_STATE_THREADS_UNREAD =
            "Pull request {} in {} has more than the {} review threads read; a code quality warning may be missed";
    public static final String BRANCH_RULES_READING = "Reading the rules of branch {} for pull request {} in {}";
    public static final String BRANCH_RULES_READ =
            "Read the rules of branch {} for pull request {} in {}: rules={}, complete={}";
    public static final String DESCRIPTION_UPDATED = "Updated the description of pull request {} in {}";
}
