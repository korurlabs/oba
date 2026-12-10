package com.korur.oba.apps.kaya.agentwork.constant;

/**
 * Log messages written just before an agent review is refused. They carry ids, names and states only, never the
 * review text or a token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentReviewExceptionLogConstant {

    private AgentReviewExceptionLogConstant() {
    }

    public static final String NOT_REVIEWER_AGENT =
            "Agent review refused, the caller is not the reviewer agent: callerId={}";
    public static final String REVIEWER_TOKEN_NOT_CONFIGURED =
            "Agent review refused, the reviewer account's token is blank: repository={}, number={}";
    public static final String REPOSITORY_NOT_ALLOWED =
            "Agent review refused, the repository is not in the review list: repository={}";
    public static final String GITHUB_NOT_CONFIGURED =
            "Agent review refused, GitHub is not connected for the agent's organization: organizationId={}";
    public static final String PULL_REQUEST_NOT_FOUND =
            "Agent review refused, GitHub has no such pull request: repository={}, number={}";
    public static final String PULL_REQUEST_NOT_OPEN =
            "Agent review refused, the pull request is not open: repository={}, number={}, state={}";
    public static final String AUTHOR_NOT_MEMBER =
            "Agent review refused, the pull request's author is no active member of the organization: "
                    + "repository={}, number={}, authorLogin={}, authorAssociation={}, organizationId={}";
    public static final String HEAD_MOVED =
            "Agent review refused, the head moved: repository={}, number={}, headSha={}, currentHeadSha={}";
}
