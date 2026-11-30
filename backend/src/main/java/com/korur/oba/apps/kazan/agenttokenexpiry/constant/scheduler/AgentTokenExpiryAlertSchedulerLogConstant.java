package com.korur.oba.apps.kazan.agenttokenexpiry.constant.scheduler;

/**
 * Log messages of the daily run over the tokens of agents that end soon.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTokenExpiryAlertSchedulerLogConstant {

    private AgentTokenExpiryAlertSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUN_COMPLETED = "Agent token expiry alerts: {} tokens of agents end by {}, {} incidents raised, {} failed";
    public static final String TOKENS_NOT_READ = "Agent token expiry alerts: the tokens that end by {} were not read; the next daily run tries again";
    public static final String TOKEN_FAILED = "Agent token expiry alert for token {} of organization {} not raised; the next daily run tries again";
}
