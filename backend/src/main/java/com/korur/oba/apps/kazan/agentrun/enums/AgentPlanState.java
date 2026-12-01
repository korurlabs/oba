package com.korur.oba.apps.kazan.agentrun.enums;

/**
 * The decision on one plan version an agent proposed. At most one version of
 * a ticket is APPROVED.
 */
public enum AgentPlanState {

    // Waiting for a person to decide.
    PROPOSED,

    // A person approved it; the build works from this version.
    APPROVED,

    // A person rejected it with a comment the next plan run reads.
    REJECTED,

    // A newer version replaced it before anyone decided.
    SUPERSEDED
}
