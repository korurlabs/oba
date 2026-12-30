package com.korur.oba.apps.skills.agentwork.enums;

/**
 * What became of GitHub's auto-merge after the reviewer agent's review was posted. The review itself is posted in
 * every case. No value says whether the pull request is in the merge queue.
 */
public enum AgentReviewAutoMerge {

    // GitHub turned on auto-merge for the approved head, so it merges the pull request once its rules pass.
    ENABLED,

    // Auto-merge was not asked for: the review asked for changes, no agent run opened the pull request, or Skills has
    // not cleared the pull request (Skills cannot find the run that opened it, the reviewer agent's own run opened it,
    // its head is not the approved one, a guard flagged it, it does not merge into the default branch, the
    // repository's size check has not passed on the approved head, without that check it changes more lines than an
    // agent's pull request may merge without a person, or the repository is listed with a folder and the rules of its
    // default branch are not sufficient). On an agent's pull request that is not cleared or got a request for
    // changes, GitHub also showed the auto-merge setting as off, or accepted turning it off. A pull request already
    // in the merge queue stays there.
    NOT_REQUESTED,

    // GitHub did not turn on auto-merge, Skills could not judge the head, an older auto-merge was not confirmed off
    // before the approval, or a request for changes or a run crossed the approval or could not be ruled out. After a
    // request for changes: its record or the turn-off of an older auto-merge failed. The pull request may still merge
    // or already be queued, so a person checks it.
    FAILED
}
