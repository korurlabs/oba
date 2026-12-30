package com.korur.oba.apps.skills.agentwork.constant;

/**
 * Log messages written just before an agent review is refused, before auto-merge of an approved agent pull request is
 * withheld, or when a pull request delivery asks for no review because no reviewer agent is configured. They carry
 * ids, names and states only, never the review text or a token.
 * The check of the reviewer agent's folder also records its start, its answer and a failed read here, and the
 * judgement of the branch rules its start and its answer.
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
    public static final String RECORDED_HEAD_MOVED =
            "Agent review refused, the recorded head moved while the approval was judged: repository={}, headSha={}, "
                    + "firstHeadSha={}, currentHeadSha={}";
    public static final String APPROVAL_DURING_OPEN_RUN =
            "Agent review refused, an approval waits for the ticket's open run: repository={}, number={}, ticketId={}";
    public static final String REVIEW_SKIPPED_NO_REVIEWER =
            "No pull request review asked: no reviewer agent is configured. deliveryId={}, repository={}, number={}";
    public static final String AUTO_MERGE_RUN_NOT_FOUND =
            "Auto-merge not requested, Skills has no run that opened the agent pull request: "
                    + "repository={}, number={}, agentRunId={}";
    public static final String AUTO_MERGE_REVIEWER_AGENT_RUN =
            "Auto-merge not requested, the reviewer agent's own run opened the agent pull request: "
                    + "repository={}, number={}, agentUserId={}";
    public static final String AUTO_MERGE_HEAD_NOT_READ =
            "Auto-merge not requested, Skills has not read the approved head of the agent pull request yet: "
                    + "repository={}, number={}, approvedHeadSha={}, recordedHeadSha={}";
    public static final String AUTO_MERGE_HEAD_FLAGGED =
            "Auto-merge not requested, Skills flagged a head of the agent pull request or could not check it: "
                    + "repository={}, number={}, agentConfigHeadSha={}, uncheckedPushHeadSha={}, "
                    + "notCheckedHeadSha={}";
    public static final String AUTO_MERGE_BASE_NOT_DEFAULT_BRANCH =
            "Auto-merge not requested, the agent pull request does not merge into the default branch: "
                    + "repository={}, number={}, baseRef={}, defaultBranch={}";
    public static final String AUTO_MERGE_TOO_LARGE =
            "Auto-merge not requested, the agent pull request changes more lines than may merge without a person, "
                    + "or GitHub did not count them: repository={}, number={}, additions={}, deletions={}, limit={}";
    public static final String AUTO_MERGE_SIZE_CHECK_NOT_PASSED =
            "Auto-merge not requested, the repository's size check has not passed on the approved head: it is "
                    + "queued or running, it concluded other than success, or it could not be read: repository={}, "
                    + "number={}, approvedHeadSha={}, checkName={}";
    public static final String AUTO_MERGE_BRANCH_RULES_NOT_SUFFICIENT =
            "Auto-merge not requested, the branch rules lack each condition that is false here: repository={}, "
                    + "number={}, branch={}, allRulesRead={}, everyTypeKnownAndNoMergeQueue={}, "
                    + "upToDateBranchWithCheckRequired={}, approvalOfLatestPushRequired={}";
    public static final String BRANCH_RULES_JUDGING = "Judging branch rules: repository={}, number={}, branch={}";
    public static final String BRANCH_RULES_JUDGED =
            "Judged branch rules: repository={}, number={}, branch={}, sufficient={}";
    public static final String SIZE_CHECK_READ_FAILED =
            "The size check of an approved agent pull request could not be read, so it counts as not passed: "
                    + "repository={}, number={}, headSha={}, checkName={}";
    public static final String PR_FOLDER_CHECKING = "Checking PR folder: repository={}, number={}, headSha={}";
    public static final String PR_FOLDER_CHECKED = "Checked PR folder: repository={}, number={}, headSha={}, state={}";
    public static final String PR_FILES_NOT_READ = "PR files not read: repository={}, number={}, headSha={}";
    public static final String PR_OUTSIDE_FOLDER =
            "Refused, PR not inside folder: repository={}, number={}, headSha={}, state={}";
    public static final String PLAN_FOLDER_CHECKING = "Checking plan folder: repository={}, planVersionId={}";
    public static final String PLAN_FOLDER_CHECKED = "Checked plan folder: repository={}, planVersionId={}, inside={}";
    public static final String PLAN_OUTSIDE_FOLDER = "Refused, plan outside folder: repository={}, planVersionId={}";
}
