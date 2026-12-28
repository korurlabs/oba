package com.korur.oba.connect.github.constant.validator;

/**
 * Log messages of the checks around a review the reviewer account posts. No message carries the token or a
 * review's text.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubReviewerValidatorLogConstant {

    private GithubReviewerValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CALL_REFUSED_NOT_CONFIGURED =
            "GitHub review refused: the oba.integrations.github-reviewer.token key is blank. Repository: {}, "
                    + "Number: {}";
    public static final String REPOSITORY_NAME_INCOMPLETE =
            "GitHub review refused: the repository name is not \"owner/name\". Repository: {}";
    public static final String REVIEW_RESPONSE_INCOMPLETE =
            "GitHub answered the review request without an ID. Repository: {}, Number: {}, Head: {}";
    public static final String AUTO_MERGE_REFUSED =
            "GitHub did not turn on auto-merge. Repository: {}, Number: {}, Head: {}, Answer: {}";
    public static final String AUTO_MERGE_READ_INCOMPLETE =
            "GitHub answered the auto-merge read without the open pull request asked for. Repository: {}, "
                    + "Number: {}, Answer: {}";
    public static final String AUTO_MERGE_TURN_OFF_REFUSED =
            "GitHub did not turn off auto-merge. Repository: {}, Number: {}, Answer: {}";
    public static final String MERGE_STATE_NODE_ID_MISSING =
            "GitHub merge state read refused: the pull request has no node ID. Repository: {}, Number: {}";
    public static final String MERGE_STATE_REFUSED =
            "GitHub answered the merge state read with errors. Repository: {}, Number: {}, Errors: {}";
    public static final String MERGE_STATE_INCOMPLETE =
            "GitHub answered the merge state read incompletely. Repository: {}, Number: {}, Missing: {}";
    public static final String PART_NODE = "data.node";
    public static final String PART_HEAD = "headRefOid";
    public static final String PART_MERGE_STATE = "mergeStateStatus";
    public static final String PART_IN_MERGE_QUEUE = "isInMergeQueue";
    public static final String PART_THREADS = "reviewThreads.nodes";
    public static final String PART_NEXT_PAGE = "reviewThreads.pageInfo.hasNextPage";
    public static final String PART_RESOLVED = "reviewThreads.nodes.isResolved";
    public static final String PART_COMMENTS = "reviewThreads.nodes.comments.nodes";
}
