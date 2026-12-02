package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the read of a ticket's agent work.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkServiceLogConstant {

    private AgentWorkServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String REVIEW_COMMENTS_UNREADABLE =
            "Review of an agent pull request could not be read on GitHub, shown as unavailable: pullRequestId={}, "
                    + "repository={}, number={}";
    public static final String REVIEW_COMMENTS_GITHUB_NOT_CONFIGURED =
            "Review of an agent pull request not read, the organization has no GitHub connection: pullRequestId={}, "
                    + "organizationId={}";

    public static final String LISTING_RUNS = "Listing the agent runs of organization {}: {}";
}
