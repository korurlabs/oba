package com.korur.oba.apps.skills.agentwork.enums;

/**
 * What the repository's own size check says about the approved head of an agent's pull request, read before Skills
 * decides whether the pull request may merge without a person. The check counts the lines the team counts, without
 * tests and generated files, so where it exists it decides the size instead of GitHub's total.
 */
public enum AgentPullRequestSizeCheckState {

    // The size check judged the approved head and passed, so the pull request is as small as the team keeps one,
    // unless a person let a larger one pass with the override label.
    PASSED,

    // A run of the size check on the approved head is still queued or running, concluded anything but success, or
    // could not be read, so nothing shows that the pull request is small enough.
    NOT_PASSED,

    // The approved head carries no run of the size check, as in a repository without that check, so GitHub's count
    // of added plus deleted lines decides.
    ABSENT
}
