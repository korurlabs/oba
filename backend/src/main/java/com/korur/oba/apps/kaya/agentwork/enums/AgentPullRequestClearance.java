package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * Purpose:
 * Whether the approved head of an agent's pull request may merge without a person, as Kaya judged it.
 *
 * Bigger picture:
 * Judged before the approval is posted, because an auto-merge turned on for an older head could merge this one as
 * soon as it is approved. A head that is not cleared, or could not be judged, needs that auto-merge turned off first.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-23
 * @updated 2026-12-23
 */
public enum AgentPullRequestClearance {

    // The review requests changes, or no agent run opened the pull request, so there is nothing to judge.
    NOT_ASKED,

    // The approved head may merge without a person.
    CLEARED,

    // The approved head waits for a person to merge it.
    NOT_CLEARED,

    // Kaya knows the pull request, but judging it failed, so nothing shows that it may merge without a person.
    NOT_JUDGED
}
