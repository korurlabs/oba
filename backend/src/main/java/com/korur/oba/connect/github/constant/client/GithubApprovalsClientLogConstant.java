package com.korur.oba.connect.github.constant.client;

/**
 * Log messages of the approvals GitHub App client. No message carries a token or the private key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubApprovalsClientLogConstant {

    private GithubApprovalsClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String OPERATION_CREATE_APPROVAL_CHECK_RUN = "create the human approval check run";
    public static final String OPERATION_FIND_APPROVAL_CHECK_RUN = "find the human approval check run";
    public static final String OPERATION_LIST_APPROVAL_CHECK_RUNS = "list the human approval check runs of a commit";
    public static final String OPERATION_CREATE_CONFLICT_CHECK_RUN = "create the merge conflict check run";
    public static final String OPERATION_CREATE_BEHIND_CHECK_RUN = "create the branch behind check run";
    public static final String OPERATION_CREATE_AGENT_CONFIGURATION_CHECK_RUN =
            "create the agent configuration check run";
    public static final String OPERATION_CREATE_PUSH_CHECK_RUN = "create the push check run";
    public static final String OPERATION_CREATE_CODE_QUALITY_CHECK_RUN = "create the code quality check run";
    public static final String OPERATION_COMPARE_COMMITS = "compare two commits";

    public static final String CALL_REFUSED_NOT_CONFIGURED =
            "GitHub approvals App call refused: one of the oba.integrations.github-approvals keys is blank. "
                    + "Operation: {}";
    public static final String TOKEN_REJECTED_RETRYING =
            "GitHub rejected the approvals App token; fetching a new one and retrying once. Operation: {}";
    public static final String CALL_FAILED_STATUS = "GitHub approvals App call failed. Operation: {}, Status: {}";
    public static final String CALL_FAILED_IO = "GitHub approvals App call failed without an answer. Operation: {}";
    public static final String CHECK_RUN_RESPONSE_INCOMPLETE =
            "GitHub answered the check run request without an ID. Repository: {}, Head: {}";
    public static final String CHECK_RUN_CREATED = "Posted the check run {} named \"{}\" on {} of {}";
    public static final String CHECK_RUN_FOUND =
            "Found the human approval check run {} with external ID {} on {} of {}";
    public static final String CHECK_RUN_NOT_FOUND =
            "No human approval check run with external ID {} on {} of {}";
    public static final String CHECK_RUN_LOOKUP_CAPPED =
            "Stopped looking for the human approval check run with external ID {} after {} pages. Head: {}, "
                    + "Repository: {}";
    public static final String COMPARISON_ABSENT = "GitHub cannot compare {} with {} in {}";
    public static final String CHECK_RUN_LIST_CAPPED =
            "Listed {} human approval check runs and stopped after {} pages; later ones are not read. Head: {}, "
                    + "Repository: {}";
}
