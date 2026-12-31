package com.korur.oba.apps.skills.agentwork.enums;

/**
 * Purpose:
 * How one head of a pull request relates to the folder the review list limits the reviewer agent to.
 *
 * Bigger picture:
 * Only a head that is inside may be decided by the agent. The other states say why not, because a head that is only
 * behind can be made to fit, and one that could not be read must be judged again.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public enum AgentReviewFolderState {

    // The entry covers the whole repository, or everything the head changes lies below the folder.
    INSIDE,

    // Every listed file lies below the folder, but the head lacks commits of the default branch; updating can fix it.
    BEHIND,

    // A file lies outside, or what is known does not show that all of them lie inside. A person decides.
    OUTSIDE,

    // GitHub gave no comparison, so nothing is known about this head. Never stored, because a later read can answer.
    UNREAD
}
