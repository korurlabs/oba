package com.korur.oba.apps.kazan.pullrequestapproval.constant.listener;

/**
 * Log messages of the listener that records who opened or pushed to a pull request.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestPusherListenerLogConstant {

    private PullRequestPusherListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PUSHER_SKIPPED_OTHER_ORGANIZATION =
            "Pull request pusher not recorded, the delivery is not of the GitHub organization: delivery={}, organizationId={}";
    public static final String PUSHER_SKIPPED_INCOMPLETE =
            "Pull request pusher not recorded, the delivery names no sender or head: delivery={}, repository={}, number={}";
}
