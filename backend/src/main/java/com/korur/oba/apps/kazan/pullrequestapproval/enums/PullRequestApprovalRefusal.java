package com.korur.oba.apps.kazan.pullrequestapproval.enums;

/**
 * Why a person cannot approve a pull request at its head, in the order the
 * checks run. The approval view shows the first that applies; an approval
 * request is refused with it.
 *
 * The approver is compared with the GitHub facts by the login on their
 * membership of the organization that owns the GitHub integration, ignoring
 * case, because GitHub logins are not case-sensitive.
 */
public enum PullRequestApprovalRefusal {

    // The approver's membership holds no GitHub login, so no fact can be compared with them.
    NO_GITHUB_LOGIN,

    // GitHub lists only the first 250 commits, so the authors of the others are unknown.
    COMMITS_INCOMPLETE,

    // A commit's author email belongs to no GitHub account, so its author is unknown.
    COMMIT_WITHOUT_LOGIN,

    // The approver opened the pull request.
    PULL_REQUEST_AUTHOR,

    // The approver opened or pushed to the pull request, as GitHub reported it to Kazan.
    PUSHER,

    // The approver authored a commit of the pull request.
    COMMIT_AUTHOR,

    // The approver owns the agent whose run opened the pull request, or owned it when that run was created.
    AGENT_OWNER,

    // The head commit is approved already.
    ALREADY_APPROVED
}
