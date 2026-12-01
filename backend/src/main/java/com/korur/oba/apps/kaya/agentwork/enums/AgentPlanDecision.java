package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * A person's decision on the newest proposed version of a plan.
 */
public enum AgentPlanDecision {
    // The build works from this version.
    APPROVE,
    // The next plan run reads the comment and proposes a new version.
    REJECT
}
