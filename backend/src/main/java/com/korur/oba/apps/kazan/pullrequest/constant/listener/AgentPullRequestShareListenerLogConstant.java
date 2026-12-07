package com.korur.oba.apps.kazan.pullrequest.constant.listener;

/**
 * Log messages of the shares Kazan makes for the pull requests agents open, and marks MERGED once merged.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentPullRequestShareListenerLogConstant {

    private AgentPullRequestShareListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_PULL_REQUEST_SHARED =
            "Agent pull request shared: shareId={}, ticketId={}, repository={}, number={}, reviewers={}";
    public static final String AGENT_SHARE_SKIPPED_TICKET_GONE =
            "Agent pull request not shared, the ticket is gone: ticketId={}, repository={}, number={}";
    public static final String AGENT_SHARE_SKIPPED_AGENT_GONE =
            "Agent pull request not shared, the agent is gone from the organization: ticketId={}, agentUserId={}";
    public static final String AGENT_SHARE_SKIPPED_AGENT_NO_ACCESS =
            "Agent pull request not shared, the agent may not share in the organization: ticketId={}, agentUserId={}, "
                    + "reason={}";
    public static final String AGENT_SHARE_FAILED =
            "Agent pull request share failed, reported on the ticket: ticketId={}, repository={}, number={}";
    public static final String AGENT_SHARE_NOT_HANDLED =
            "Agent pull request share could not run or report its failure: ticketId={}, repository={}, number={}";
    public static final String AGENT_SHARES_NOT_MARKED_MERGED =
            "Shares of a merged agent pull request could not be marked MERGED: organizationId={}, repository={}, "
                    + "number={}";

    // Reasons the agent may not share, one per access check a person's share passes.
    public static final String REASON_USER_NOT_ACTIVE = "agent user not active";
    public static final String REASON_MEMBERSHIP_NOT_ACTIVE = "membership missing or not active";
    public static final String REASON_ORGANIZATION_NOT_ACTIVE = "organization not active";
    public static final String REASON_ROLE_TOO_LOW = "role below MEMBER";
    public static final String REASON_NO_KAZAN_ACCESS = "no Kazan access";
}
