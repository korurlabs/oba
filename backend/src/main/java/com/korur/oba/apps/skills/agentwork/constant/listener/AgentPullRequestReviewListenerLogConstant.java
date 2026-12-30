package com.korur.oba.apps.skills.agentwork.constant.listener;

/**
 * Log messages of the listener that asks the reviewer agent to review a pull request. They carry ids, names and
 * statuses only.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentPullRequestReviewListenerLogConstant {

    private AgentPullRequestReviewListenerLogConstant() {
    }

    public static final String REVIEW_SKIPPED_NO_ROUTINE =
            "No pull request review asked: the reviewer agent has no usable routine. deliveryId={}, agentUserId={}, "
                    + "repository={}, number={}";
    public static final String REVIEW_HELD_BY_OPEN_RUN =
            "No pull request review asked while the ticket has an open run: deliveryId={}, repository={}, number={}, "
                    + "headSha={}";
    public static final String REVIEW_FIRE_NOT_STARTED =
            "Pull request review asked, but the reviewer's routine did not start: deliveryId={}, agentUserId={}, "
                    + "repository={}, number={}, headSha={}, status={}";
    public static final String REVIEW_FIRED =
            "Pull request review asked: deliveryId={}, agentUserId={}, repository={}, number={}, headSha={}";
}
