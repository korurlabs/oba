package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * Purpose:
 * Says why an action that a run of a duty proposed was not approved, as the brief of a duty run serves it.
 *
 * Bigger picture:
 * An expiry is computed from the age of the proposal and never stored, so this is no value of a stored verdict.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
public enum AgentRunUnapprovedActionOutcome {

    // The reviewer refused the action and gave a reason.
    REFUSED,

    // No verdict came in time, which counts as refused.
    EXPIRED
}
