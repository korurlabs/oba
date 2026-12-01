package com.korur.oba.apps.kazan.pullrequestapproval.constant.service;

/**
 * Log message constants for Kazan's copy of the agent runs of its tickets.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestRunLinkServiceLogConstant {

    private PullRequestRunLinkServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUN_RECORDED = "Agent run recorded for the approval check: {}. Ticket: {}, agent: {}, owner at the run: {}";
    public static final String RUN_ALREADY_RECORDED = "Agent run {} was recorded before, so it is not stored again. Ticket: {}";
    public static final String PULL_REQUEST_RECORDED = "Pull request of agent run {} recorded for the approval check. Repository: {}, number: {}, ticket: {}";
}
