package com.korur.oba.apps.skills.agentwork.constant.service;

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
    public static final String ROW_FINDING =
            "Finding the agent pull request to judge: repository={}, number={}, event={}";
    public static final String ROW_FOUND =
            "Agent pull request to judge looked up: repository={}, number={}, found={}";
    public static final String CLEARANCE_JUDGING =
            "Judging the clearance: repository={}, number={}, headSha={}";
    public static final String CLEARANCE_JUDGED =
            "Clearance judged: repository={}, number={}, clearance={}";
    public static final String AUTO_MERGE_CHECKING =
            "Checking for an older auto-merge: repository={}, number={}, clearance={}, alreadyOff={}";
    public static final String AUTO_MERGE_CHECKED =
            "Older auto-merge checked: repository={}, number={}, clearance={}, offOrMayStay={}";
    public static final String AUTO_MERGE_FAILED =
            "Turning on auto-merge for a cleared agent pull request failed; the review stays posted: repository={}, "
                    + "number={}, headSha={}";
    public static final String AUTO_MERGE_JUDGEMENT_FAILED =
            "Judging whether an agent pull request may merge without a person failed; it counts as not cleared: "
                    + "repository={}, number={}, headSha={}";
    public static final String AUTO_MERGE_READ_FAILED =
            "Reading the auto-merge of an agent pull request failed; it goes off unless cleared: repository={}, "
                    + "number={}, headSha={}";
    public static final String AUTO_MERGE_TURN_OFF_FAILED =
            "This attempt to turn off the auto-merge of an agent pull request is not confirmed: repository={}, "
                    + "number={}, headSha={}";
    public static final String AUTO_MERGE_MAY_BE_ON =
            "Auto-merge was not confirmed off before the approval of an agent pull request; it may merge by itself, "
                    + "so a person must check it: repository={}, number={}, headSha={}";
    public static final String SIZE_CHECK_READ =
            "Size check of an approved agent pull request read: repository={}, number={}, headSha={}, sizeCheck={}";
    public static final String VERDICT_RECORD_FAILED =
            "The verdict of a posted agent review was not recorded; the sweep may ask for its review again, and "
                    + "after a request for changes a person must check it: repository={}, number={}, headSha={}";
    public static final String APPROVAL_LINK_CHANGED =
            "An approval was not recorded, because the link of the last request for changes is not the one read before "
                    + "it was posted: repository={}, number={}, headSha={}";
    public static final String AUTO_MERGE_RECHECK_FAILED =
            "Reading an approved agent pull request again failed; it may not merge without a person: repository={}, "
                    + "number={}, headSha={}";
    public static final String AUTO_MERGE_WITHHELD =
            "An approved agent pull request may not merge without a person: repository={}, number={}, headSha={}, "
                    + "rowFound={}, changesRequested={}, openRun={}";
    public static final String REVIEW_HOLD_CHECKING =
            "Checking whether an open run holds a review: organizationId={}, repository={}, number={}";
    public static final String REVIEW_HOLD_CHECKED =
            "Open run that holds a review checked: repository={}, number={}, held={}";
    public static final String REVIEW_ASK_HELD =
            "No pull request review asked while the ticket has an open run: agentPullRequestId={}, headSha={}";
    public static final String REVIEW_ASK_RECORDING =
            "Recording a pull request review ask: organizationId={}, repository={}, number={}, headSha={}";
    public static final String REVIEW_ASK_RECORDED =
            "Pull request review ask recorded: repository={}, number={}, headSha={}, agentPullRequests={}";
    public static final String REVIEW_ASK_CHECKING =
            "Checking whether an agent pull request waits for a review ask: agentPullRequestId={}, headSha={}";
    public static final String REVIEW_ASK_CHECKED =
            "Agent pull request review ask checked: agentPullRequestId={}, asked={}";
    public static final String REVIEW_ASK_CLAIM_LOST =
            "No pull request review asked: the agent pull request changed since the sweep read it: "
                    + "agentPullRequestId={}, headSha={}";
    public static final String REVIEW_ASKED =
            "Pull request review asked again by the sweep: agentPullRequestId={}, agentUserId={}, repository={}, "
                    + "number={}, headSha={}, fired={}";
    public static final String MERGE_FOLLOWING_UP = "Following up an agent pull request: agentPullRequestId={}";
    public static final String MERGE_FOLLOWED_UP = "Pull request followed up: agentPullRequestId={}, warningDue={}";
    public static final String MERGE_RETRYING = "Retrying a stuck merge: agentPullRequestId={}, headSha={}";
    public static final String MERGE_RETRIED = "Stuck merge retried: agentPullRequestId={}, headSha={}, clearance={}";
    public static final String MERGE_NO_LONGER_ALLOWED =
            "A cleared head may no longer merge by itself: agentPullRequestId={}, headSha={}, openAtThisHead={}, "
                    + "leftToPerson={}, newRequestForChanges={}, flagged={}, openRun={}";
    public static final String HOSTED_CREDIT_CHECKING =
            "Checking an agent pull request description for the hosted credit: repository={}, number={}";
    public static final String HOSTED_CREDIT_CHECKED =
            "Agent pull request description checked for the hosted credit: repository={}, number={}, removed={}";
    public static final String HOSTED_CREDIT_READ_FAILED =
            "The description of a pull request was not read; the reviewer agent is asked anyway and may flag the "
                    + "hosted credit: repository={}, number={}";
    public static final String HOSTED_CREDIT_REMOVE_FAILED =
            "The hosted credit was not removed from an agent pull request description; the reviewer agent is asked "
                    + "anyway and may flag it: repository={}, number={}";
    public static final String REVIEW_LAST_ASK =
            "Last pull request review ask for this head; without a verdict a person must review it: "
                    + "agentPullRequestId={}, repository={}, number={}, headSha={}, maxAsks={}";
}
