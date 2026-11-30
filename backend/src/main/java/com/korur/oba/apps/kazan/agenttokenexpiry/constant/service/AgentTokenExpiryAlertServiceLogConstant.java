package com.korur.oba.apps.kazan.agenttokenexpiry.constant.service;

/**
 * Log messages of the alerts that an agent's token ends soon.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTokenExpiryAlertServiceLogConstant {

    private AgentTokenExpiryAlertServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TOKEN_ENDING = "Token {} ({}) of agent {} in organization {} ends at {}; incident {}";
    public static final String TOKEN_ALREADY_ALERTED = "Token {} of agent {} already raised an expiry incident";
}
