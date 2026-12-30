package com.korur.oba.apps.skills.agentwork.enums;

/**
 * Purpose:
 * Whether the approved head of an agent's pull request may merge without a person, as Skills judged it.
 *
 * Bigger picture:
 * Judged before the approval is posted, because an auto-merge turned on for an older head could merge this one as
 * soon as it is approved. A head that is not cleared, or could not be judged, needs that auto-merge turned off first.
 * A cleared head is judged again around the step that turns auto-merge on, because a request for changes or a run can
 * cross the approval.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-23
 * @updated 2026-12-28
 */
public enum AgentPullRequestClearance {

    // The review requests changes, or no agent run opened the pull request, so there is nothing to judge. Judged
    // again: the head was not cleared before.
    NOT_ASKED,

    // The approved head may merge without a person.
    CLEARED,

    // The head waits for a person: it was not cleared or lost its clearance, a run is open, or changes were requested.
    NOT_CLEARED,

    // Skills knows the pull request, but judging it failed, so nothing shows that it may merge without a person.
    NOT_JUDGED
}
