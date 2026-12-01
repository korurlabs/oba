package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of Kaya's copy of agent tickets. They carry ids, keys and stages only, never ticket text.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTicketServiceLogConstant {

    private AgentTicketServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TICKET_RECORDED =
            "Agent ticket copy recorded: ticketId={}, key={}, stage={}, inserted={}";
    public static final String AGENT_ASSIGNED_RECORDED =
            "Agent assignee recorded on the ticket copy: ticketId={}, agentUserId={}";
    public static final String ASSIGNEES_REMOVED =
            "Agent assignees removed from the ticket copy: ticketId={}, removed={}";
    public static final String TICKETS_CLOSED =
            "Agent ticket copies closed: ticketIds={}, closure={}";
}
