package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the agent review service. They carry ids, names and events only, never the review text.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentReviewServiceLogConstant {

    private AgentReviewServiceLogConstant() {
    }

    public static final String REVIEW_POSTING =
            "Posting an agent review: agentUserId={}, repository={}, number={}, event={}, headSha={}";
    public static final String REVIEW_POSTED =
            "Agent review posted: agentUserId={}, repository={}, number={}, event={}, reviewId={}, state={}, "
                    + "autoMerge={}";
    public static final String AUTO_MERGE_FAILED =
            "Auto-merge of an approved agent pull request was not turned on; the review stays posted: repository={}, "
                    + "number={}, headSha={}";
}
