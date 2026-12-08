package com.korur.oba.apps.kazan.pullrequest.constant.listener;

/**
 * Log messages of the shares Kazan makes for the pull requests agents open, and marks MERGED once merged.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentPullRequestShareListenerLogConstant {

    private AgentPullRequestShareListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_PULL_REQUEST_SHARING =
            "Agent pull request to share: ticketId={}, agentUserId={}, repository={}, number={}";
    public static final String AGENT_PULL_REQUEST_SHARE_HANDLED =
            "Agent pull request share handled: ticketId={}, repository={}, number={}, shared={}";
    public static final String AGENT_SHARE_SKIPPED_TICKET_GONE =
            "Agent pull request not shared, the ticket is gone: ticketId={}, repository={}, number={}";
    public static final String AGENT_SHARE_SKIPPED_AGENT_MAY_NOT_SHARE =
            "Agent pull request not shared, the agent is gone from the organization or may not share there: "
                    + "ticketId={}, agentUserId={}";
    public static final String AGENT_SHARE_FAILED =
            "Agent pull request share failed, reported on the ticket: ticketId={}, repository={}, number={}";
    public static final String AGENT_SHARE_NOT_HANDLED =
            "Agent pull request share could not run or report its failure: ticketId={}, repository={}, number={}";
    public static final String AGENT_SHARES_NOT_MARKED_MERGED =
            "Shares of a merged agent pull request could not be marked MERGED: organizationId={}, repository={}, "
                    + "number={}";
}
