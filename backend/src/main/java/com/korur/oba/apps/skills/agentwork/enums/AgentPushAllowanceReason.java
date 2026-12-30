package com.korur.oba.apps.skills.agentwork.enums;

/**
 * Why Skills allows or refuses an agent session's push to a branch. The session's hook shows a sentence per
 * reason and refuses a push on any reason it does not know, so a value added here is refused by older hooks
 * until they learn it.
 */
public enum AgentPushAllowanceReason {

    // The caller is not an agent but a person's machine, and only agents are held to their own branches.
    NOT_AN_AGENT,

    // The branch is the one a running run of this agent was served, and no pull request is open on it yet.
    OWN_RUN,

    // The branch is the head of this agent's open pull request, which has pushes left.
    OWN_PULL_REQUEST,

    // This agent's open pull request on the branch used every push it may get.
    PUSHES_USED,

    // A head of this agent's open pull request on the branch changed agent configuration, which a person
    // reviews; the refusal holds for every later push to that pull request.
    AGENT_CONFIGURATION,

    // GitHub reported a head of this agent's open pull request on the branch that Skills could not check yet,
    // or Skills has no approvals App to check heads with or no main GitHub App set up for the organization to
    // take pushes in. A push now would be neither counted nor checked, so the agent waits until a sweep has
    // checked the head GitHub shows.
    HEAD_NOT_CHECKED,

    // The branch is the head of another agent's open pull request, or of one whose run is gone.
    OTHER_AGENT,

    // Any other branch: not this agent's to push to.
    NOT_OWN_BRANCH,

    // The branch is this agent's, but the push comes from another session than the one of the run that owns
    // it, such as a plan run's session; or the request carries no session id while one is required.
    NOT_THE_RUN_SESSION
}
