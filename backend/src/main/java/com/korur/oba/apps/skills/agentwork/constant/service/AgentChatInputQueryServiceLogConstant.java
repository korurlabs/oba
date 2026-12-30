package com.korur.oba.apps.skills.agentwork.constant.service;

/**
 * Log messages of the reads of the chat inputs people give agents. They never hold the input's text, which is a
 * person's own words.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentChatInputQueryServiceLogConstant {

    private AgentChatInputQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String READING_CHAT_INPUTS =
            "Reading the chat inputs of a ticket: organizationId={}, ticketId={}";
    public static final String CHAT_INPUTS_READ =
            "Chat inputs of a ticket read: organizationId={}, ticketId={}, inputs={}";
}
