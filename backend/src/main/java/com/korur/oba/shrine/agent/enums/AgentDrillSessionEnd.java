package com.korur.oba.shrine.agent.enums;

/**
 * How the agent session of a drill run ended, named on
 * {@link com.korur.oba.shrine.agent.event.AgentDrillRunSessionEndedEvent} so the compliance app records why
 * the drill run failed.
 */
public enum AgentDrillSessionEnd {

    // The session finished; the drill run is completed or the agent stopped early.
    SUCCEEDED,

    // The session reported a failure, or the run could not be fired or started.
    FAILED,

    // No finish arrived before the run's deadline.
    TIMED_OUT,

    // The run was cancelled: the drill run was cancelled or is no longer live.
    CANCELLED
}
