package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the read of a ticket's agent work.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkServiceLogConstant {

    private AgentWorkServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String LISTING_RUNS = "Listing the agent runs of organization {}: {}";
    public static final String READING_AGENT_WORK = "Reading the agent work of ticket {} on board {} in organization {}";
    public static final String AGENT_WORK_READ = "Read the agent work of ticket {}: {} runs, {} plan versions";
    public static final String RUN_SESSION_HIDDEN = "Left out the session of run {}: the sessions of agent {} are not the reader's to read";
}
