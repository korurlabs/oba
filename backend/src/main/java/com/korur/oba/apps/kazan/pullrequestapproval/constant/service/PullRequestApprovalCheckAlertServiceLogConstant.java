package com.korur.oba.apps.kazan.pullrequestapproval.constant.service;

/**
 * Log messages of the alerts on approval checks without an approval.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestApprovalCheckAlertServiceLogConstant {

    private PullRequestApprovalCheckAlertServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String HEAD_SHA_MALFORMED = "Pull request #{} of {} skipped: its head {} is no full commit SHA";
    public static final String CHECK_WITHOUT_APPROVAL = "Approval check run {} on {} of {} #{} has no stored approval (external ID {}); incident {}";
    public static final String CHECK_ALREADY_ALERTED = "Approval check run {} on {} of {} already raised an incident";
    public static final String CHECK_RUNS_OVER_LIMIT = "Approval check runs on {} of {} #{} exceed the read limit; incident {}";
    public static final String HEAD_ALREADY_ALERTED = "Approval check runs on {} of {} already raised a read limit incident";
    public static final String REPOSITORY_CHECKED = "Approval checks of {}: {} open pull requests, {} closed since {}, {} heads, {} incidents raised; mark {}";
}
