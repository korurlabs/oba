package com.korur.oba.apps.kazan.pullrequestapproval.constant.scheduler;

/**
 * Log messages of the scheduled round over the approval checks of the listed repositories.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestApprovalCheckSchedulerLogConstant {

    private PullRequestApprovalCheckSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String ENABLED = "Approval check alerts on: every {} for {} repositories";
    public static final String DISABLED_APPROVALS_APP = "Approval check alerts off: the approvals GitHub App is not configured";
    public static final String DISABLED_GITHUB_APP = "Approval check alerts off: the GitHub App that reads pull requests is not configured";
    public static final String DISABLED_NO_REPOSITORIES = "Approval check alerts off: no repository is listed for approvals";
    public static final String REPOSITORY_FAILED = "Approval checks of {} not read; the next round tries again";
}
