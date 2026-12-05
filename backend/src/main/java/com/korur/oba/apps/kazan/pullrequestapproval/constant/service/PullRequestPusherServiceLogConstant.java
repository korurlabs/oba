package com.korur.oba.apps.kazan.pullrequestapproval.constant.service;

/**
 * Log message constants for the pusher record of pull requests.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestPusherServiceLogConstant {

    private PullRequestPusherServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PUSHER_RECORDED = "Pull request pusher recorded: {} ({}). Repository: {}, number: {}, headSha: {}, delivery: {}";
    public static final String PUSHER_ALREADY_RECORDED = "Pull request delivery {} was recorded before, so its pusher is not stored again. Repository: {}, number: {}";
}
