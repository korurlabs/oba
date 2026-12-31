package com.korur.oba.apps.skills.agentwork.enums;

/**
 * Where an agent run stands. A run waits QUEUED, is RUNNING while the agent
 * works and ends in one of the other states, which it never leaves. At most
 * one run of a ticket is QUEUED or RUNNING.
 */
public enum AgentRunState {

    // Written and waiting for the agent to start it.
    QUEUED,

    // Started by the agent's session.
    RUNNING,

    // The agent finished the work.
    SUCCEEDED,

    // The agent reported a failure, or the run could not be fired.
    FAILED,

    // No finish arrived before the run's deadline.
    TIMED_OUT,

    // Stopped by a person or by a change to the ticket before it ended.
    CANCELLED
}
